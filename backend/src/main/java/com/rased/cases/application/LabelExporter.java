package com.rased.cases.application;

import com.rased.cases.domain.CaseStatus;
import com.rased.cases.domain.ReviewCase;
import com.rased.cases.port.CaseStore;
import com.rased.intake.api.PaymentDetails;
import com.rased.intake.api.PaymentLookup;
import com.rased.screening.api.EvidenceDetails;
import com.rased.screening.api.ScreeningApi;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Turns analysts' decisions into new labelled name pairs for the accuracy set (US-12, FR-CAS-06,
 * AC-US-12.4), in the format of {@code labelled-pairs.csv}: {@code id,name_a,name_b,label,kind}.
 *
 * <p>Only cases held for a name match alone are used, so the label is about the name: cleared
 * means "not the listed person" (0), escalated means "the listed person" (1). A case also held for
 * a behaviour rule may have been escalated for that rule, so it says nothing sure about the name.
 * One row per payment party and list name that was a hit. When analysts labelled the same pair
 * both ways, the pair is left out: a disagreement is not a label.
 *
 * <p>The rows hold customers' names as written: review them before adding them to the repository
 * (in a bank, the file stays inside the bank).
 */
@Service
public class LabelExporter {

    /** First id of exported rows, well above the generated set's ids (1 to 1,200). */
    public static final int FIRST_ID = 100_001;

    static final String HEADER = "id,name_a,name_b,label,kind";
    private static final Set<CaseStatus> DECIDED =
            Set.of(CaseStatus.CLEARED, CaseStatus.ESCALATED, CaseStatus.REPORT_DRAFTED);
    private static final int PAGE = 500;

    private final CaseStore store;
    private final PaymentLookup payments;
    private final ScreeningApi screening;

    public LabelExporter(CaseStore store, PaymentLookup payments, ScreeningApi screening) {
        this.store = store;
        this.payments = payments;
        this.screening = screening;
    }

    /** The labelled pairs, oldest case first. */
    public List<Label> labels() {
        var byPair = new LinkedHashMap<Pair, Label>();
        var disputed = new HashSet<Pair>();
        for (ReviewCase c : decidedCases()) {
            if (c.decisionId().isEmpty() || !c.holdReasons().equals(List.of("SANCTIONS_MATCH"))) {
                continue;
            }
            Optional<PaymentDetails> payment = payments.find(c.paymentId());
            if (payment.isEmpty()) {
                continue; // removed by retention
            }
            boolean match = c.status() != CaseStatus.CLEARED;
            for (EvidenceDetails e : screening.evidenceFor(c.paymentId())) {
                if (!e.hit() || e.matchedName() == null) {
                    continue;
                }
                String party = "DEBTOR".equals(e.party())
                        ? payment.get().debtor().name()
                        : payment.get().creditor().name();
                var pair = new Pair(party, e.matchedName());
                Label earlier = byPair.get(pair);
                if (earlier != null && earlier.match() != match) {
                    disputed.add(pair);
                } else if (earlier == null) {
                    byPair.put(
                            pair,
                            new Label(party, e.matchedName(), match, match ? "analyst_escalated" : "analyst_cleared"));
                }
            }
        }
        disputed.forEach(byPair::remove);
        return List.copyOf(byPair.values());
    }

    /** {@link #labels()} as CSV, ids from {@link #FIRST_ID}, quoted like {@code labelled-pairs.csv}. */
    public String csv() {
        var out = new StringBuilder(HEADER).append('\n');
        int id = FIRST_ID;
        for (Label l : labels()) {
            out.append(id++)
                    .append(',')
                    .append(quote(l.nameA()))
                    .append(',')
                    .append(quote(l.nameB()))
                    .append(',')
                    .append(l.match() ? '1' : '0')
                    .append(',')
                    .append(l.kind())
                    .append('\n');
        }
        return out.toString();
    }

    private List<ReviewCase> decidedCases() {
        var all = new ArrayList<ReviewCase>();
        for (int page = 0; ; page++) {
            CaseStore.Page p = store.queue(DECIDED, page, PAGE);
            all.addAll(p.items());
            if ((long) (page + 1) * PAGE >= p.total() || p.items().isEmpty()) {
                break;
            }
        }
        all.sort(Comparator.comparing(ReviewCase::openedAt).thenComparing(ReviewCase::id));
        return all;
    }

    static String quote(String s) {
        return '"' + s.replace("\"", "\"\"").replace('\n', ' ').replace('\r', ' ') + '"';
    }

    private record Pair(String nameA, String nameB) {}

    /**
     * @param nameA the payment party's name as written
     * @param nameB the list name it matched (normalised)
     * @param match true when the analyst escalated (the listed person)
     * @param kind {@code analyst_cleared} or {@code analyst_escalated}
     */
    public record Label(String nameA, String nameB, boolean match, String kind) {}
}
