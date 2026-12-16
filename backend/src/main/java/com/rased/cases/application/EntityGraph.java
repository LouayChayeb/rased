package com.rased.cases.application;

import com.rased.intake.api.PaymentDetails;
import com.rased.intake.api.PaymentLookup;
import com.rased.screening.api.DecisionQuery;
import com.rased.screening.api.EvidenceDetails;
import com.rased.screening.api.ScreeningApi;
import com.rased.screening.api.ScreeningResult;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Entity Explorer: the payments around a party, an account or a payment, drawn as a graph of
 * parties, masked accounts, payments, countries and the list entries they were scored against.
 * Built only from stored payments and decisions; one hop at a time, the screen expands further.
 *
 * <p>Parties are told apart by their name as written (any case): Rased keeps no customer master
 * data, so two people with the same name are one node. Accounts are masked, so two accounts with
 * the same first and last four characters are one node too.
 */
@Service
public class EntityGraph {

    /** At most this many payments around one entity, newest first. */
    public static final int PAYMENT_LIMIT = 25;

    private final PaymentLookup payments;
    private final ScreeningApi screening;

    public EntityGraph(PaymentLookup payments, ScreeningApi screening) {
        this.payments = payments;
        this.screening = screening;
    }

    public enum Kind {
        PARTY,
        ACCOUNT,
        PAYMENT
    }

    public record Node(String id, String type, String label, Map<String, String> props) {}

    public record Edge(String id, String source, String target, String relation) {}

    /** {@code truncated}: more payments exist than were drawn. */
    public record Graph(String focus, List<Node> nodes, List<Edge> edges, boolean truncated) {}

    public static String partyId(String name) {
        return "party:" + name.trim().toLowerCase(Locale.ROOT);
    }

    public Graph around(Kind kind, String key) {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("key is required");
        }
        List<PaymentDetails> found = switch (kind) {
            case PARTY -> payments.findMaskedByParty(key, PAYMENT_LIMIT);
            case ACCOUNT -> payments.findMaskedByAccount(key.trim(), PAYMENT_LIMIT);
            case PAYMENT -> payments.findMasked(List.of(UUID.fromString(key.trim())));
        };
        String focus = switch (kind) {
            case PARTY -> partyId(key);
            case ACCOUNT -> "account:" + key.trim();
            case PAYMENT -> "payment:" + key.trim();
        };
        Map<UUID, ScreeningResult> decisions = found.isEmpty()
                ? Map.of()
                : screening
                        .decisions(new DecisionQuery(
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.of(found.stream()
                                        .map(PaymentDetails::paymentId)
                                        .toList()),
                                0,
                                DecisionQuery.MAX_SIZE))
                        .items()
                        .stream()
                        .collect(Collectors.toMap(ScreeningResult::paymentId, Function.identity()));
        var b = new Builder();
        for (PaymentDetails p : found) {
            b.payment(p, Optional.ofNullable(decisions.get(p.paymentId())));
        }
        return new Graph(focus, b.nodes(), b.edges(), found.size() >= PAYMENT_LIMIT);
    }

    private final class Builder {

        private final Map<String, Node> nodes = new LinkedHashMap<>();
        private final Map<String, Edge> edges = new LinkedHashMap<>();

        void payment(PaymentDetails p, Optional<ScreeningResult> d) {
            String pid = "payment:" + p.paymentId();
            var props = new LinkedHashMap<String, String>();
            props.put("paymentId", p.paymentId().toString());
            props.put("amount", p.amount().stripTrailingZeros().toPlainString());
            props.put("currency", p.currency());
            props.put("channel", p.channel());
            props.put("receivedAt", p.receivedAt().toString());
            d.ifPresent(x -> {
                props.put("outcome", x.outcome().name());
                props.put("riskScore", x.riskScore().toPlainString());
                props.put("holdReasons", String.join(",", x.holdReasons()));
            });
            node(pid, "payment", p.endToEndId(), props);
            String debtor = party(p.debtor(), pid, "INITIATED_TRANSACTION", true);
            String creditor = party(p.creditor(), pid, "RECEIVED_TRANSACTION", false);
            if (d.map(x -> x.outcome() == ScreeningResult.Outcome.HOLD).orElse(false)) {
                for (EvidenceDetails e : screening.evidenceFor(p.paymentId())) {
                    String lid = "listed:" + e.listVersion() + ":" + e.entryRef();
                    node(
                            lid,
                            "listed",
                            e.matchedName(),
                            Map.of(
                                    "listVersion", e.listVersion(),
                                    "entryRef", e.entryRef(),
                                    "finalScore", e.finalScore().toPlainString()));
                    String from = e.party().equals("DEBTOR") ? debtor : creditor;
                    edge(from, lid, e.hit() ? "MATCHED_SANCTIONS_ENTITY" : "SCORED_AGAINST");
                }
            }
        }

        /** Adds the party, its account and country; returns the party's node id. */
        private String party(PaymentDetails.Party party, String paymentNode, String relation, boolean sends) {
            String id = partyId(party.name());
            node(id, "party", party.name(), Map.of("country", party.country()));
            String account = "account:" + party.accountMasked();
            node(account, "account", party.accountMasked(), Map.of("country", party.country()));
            edge(id, account, "OWNS_ACCOUNT");
            if (sends) {
                edge(account, paymentNode, relation);
            } else {
                edge(paymentNode, account, relation);
            }
            String country = "country:" + party.country();
            node(country, "country", party.country(), Map.of());
            edge(id, country, "LOCATED_IN");
            return id;
        }

        private void node(String id, String type, String label, Map<String, String> props) {
            nodes.putIfAbsent(id, new Node(id, type, label, Map.copyOf(props)));
        }

        private void edge(String source, String target, String relation) {
            String id = source + ">" + relation + ">" + target;
            edges.putIfAbsent(id, new Edge(id, source, target, relation));
        }

        List<Node> nodes() {
            return new ArrayList<>(nodes.values());
        }

        List<Edge> edges() {
            return new ArrayList<>(edges.values());
        }
    }
}
