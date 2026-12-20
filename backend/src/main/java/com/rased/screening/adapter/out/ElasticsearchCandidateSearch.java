package com.rased.screening.adapter.out;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.query_dsl.BoolQuery;
import co.elastic.clients.elasticsearch.core.search.Hit;
import com.rased.lists.api.PublishedListVersion;
import com.rased.screening.domain.Candidate;
import com.rased.screening.port.CandidateSearch;
import com.rased.shared.ListVersionId;
import com.rased.shared.name.NameNormalizer;
import com.rased.shared.name.NormalizedName;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * Candidate search in the list indices built by the {@code lists} module (ADR-0007). A list entry
 * is a candidate when any of these agree with the screened name:
 *
 * <ul>
 *   <li>a normalised token ({@code tokens}, exact),
 *   <li>a spelling key ({@code keys}, exact): catches Arabic and Latin spellings of one name,
 *   <li>a name word within a small edit distance ({@code names}, fuzzy): catches typos.
 * </ul>
 *
 * <p>The net is wide on purpose; {@code MatchScorer} decides what is a hit. Connector markers
 * (BIN, AL...) are left out of the query, because they would match half the list.
 */
class ElasticsearchCandidateSearch implements CandidateSearch {

    private static final List<String> FIELDS =
            List.of("entry_ref", "list_version", "names", "birth_year", "nationalities");

    private final ElasticsearchClient client;
    private final NameNormalizer normalizer = new NameNormalizer();

    ElasticsearchCandidateSearch(ElasticsearchClient client) {
        this.client = client;
    }

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    public List<Candidate> search(NormalizedName name, List<PublishedListVersion> versions, int limit) {
        Set<String> tokens = name.nameTokens();
        Set<String> keys = new TreeSet<>(name.spellingKeys());
        keys.removeIf(NormalizedName::isMarker);
        if (tokens.isEmpty() || versions.isEmpty()) {
            return List.of();
        }
        List<String> indices =
                versions.stream().map(PublishedListVersion::searchIndex).toList();
        try {
            var response = client.search(
                    s -> s.index(indices)
                            .size(limit)
                            .source(src -> src.filter(f -> f.includes(FIELDS)))
                            .query(q -> q.bool(b -> query(b, tokens, keys))),
                    Map.class);
            var candidates = new ArrayList<Candidate>();
            for (Hit<Map> hit : response.hits().hits()) {
                candidates.add(toCandidate((Map<String, Object>) hit.source()));
            }
            return candidates;
        } catch (IOException e) {
            throw new UncheckedIOException("candidate search failed", e);
        }
    }

    private static BoolQuery.Builder query(BoolQuery.Builder b, Set<String> tokens, Set<String> keys) {
        b.should(sh -> sh.terms(t -> t.field("tokens").terms(v -> v.value(values(tokens)))));
        if (!keys.isEmpty()) {
            b.should(sh -> sh.terms(t -> t.field("keys").terms(v -> v.value(values(keys)))));
        }
        // Typos only after the first letter, and at most 10 spellings tried per word: an open fuzzy
        // query on 20,000 names was the slowest part of screening under load (T-6.1). A different
        // first letter (Kaddafi / Qaddafi) is still found through the spelling keys above.
        b.should(sh -> sh.match(m -> m.field("names")
                .query(String.join(" ", tokens))
                .fuzziness("AUTO")
                .prefixLength(1)
                .maxExpansions(10)));
        b.minimumShouldMatch("1");
        return b;
    }

    private static List<FieldValue> values(Collection<String> strings) {
        return strings.stream().map(FieldValue::of).toList();
    }

    @SuppressWarnings("unchecked")
    private Candidate toCandidate(Map<String, Object> source) {
        var names = new ArrayList<NormalizedName>();
        for (String n : (List<String>) source.getOrDefault("names", List.of())) {
            NormalizedName normalized = normalizer.normalize(n);
            if (!normalized.isEmpty()) {
                names.add(normalized);
            }
        }
        if (names.isEmpty()) {
            names.add(new NormalizedName(new TreeSet<>()));
        }
        var nationalities = new LinkedHashSet<String>();
        for (String country : (List<String>) source.getOrDefault("nationalities", List.of())) {
            CountryCodes.toIsoCode(country).ifPresent(nationalities::add);
        }
        Object birthYear = source.get("birth_year");
        return new Candidate(
                parseVersion((String) source.get("list_version")),
                (String) source.get("entry_ref"),
                names,
                birthYear instanceof Number n ? Optional.of(n.intValue()) : Optional.empty(),
                nationalities);
    }

    /** Reads {@code OFAC_SDN#3} back into a {@link ListVersionId}. */
    static ListVersionId parseVersion(String text) {
        try {
            return ListVersionId.parse(text);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("bad list_version in index: " + text, e);
        }
    }
}
