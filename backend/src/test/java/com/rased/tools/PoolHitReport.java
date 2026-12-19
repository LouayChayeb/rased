package com.rased.tools;

import com.rased.lists.domain.ListEntry;
import com.rased.lists.domain.OfacSdnParser;
import com.rased.lists.domain.UnConsolidatedParser;
import com.rased.screening.adapter.out.YamlScoringRules;
import com.rased.screening.domain.MatchScorer;
import com.rased.screening.domain.ScoringRules;
import com.rased.shared.name.NameNormalizer;
import com.rased.shared.name.NormalizedName;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Temporary analysis: which load-test names are list hits, with and without common words. */
public final class PoolHitReport {
    static final String[] FIRST = {"Mohamed", "Ahmed", "Sami", "Leila", "Nour", "Youssef", "Amine", "Rania", "Hela",
        "Sofiane", "Karim", "Ines", "Mariem", "Walid", "Sana", "Omar", "Yasmine", "Hatem", "Asma", "Bilel"};
    static final String[] LAST = {"Ben Ali", "Trabelsi", "Gharbi", "Jlassi", "Bouzid", "Riahi", "Mansour", "Saidi",
        "Haddad", "Ben Salah", "Chaabane", "Khelifi", "Mejri", "Ayari", "Hammami", "Ferchichi", "Dridi", "Zouari"};
    static final String[] COMPANIES = {"Atlas Export SARL", "Medina Textiles", "Carthage Logistics",
        "Sfax Olive Oil Co", "Djerba Tours", "Sahel Pharma", "Bizerte Marine", "Tunis Software House"};

    public static void main(String[] args) throws Exception {
        List<ListEntry> entries = new ArrayList<>();
        entries.addAll(new OfacSdnParser().parse(Files.readAllBytes(Path.of(args[0]))));
        entries.addAll(new UnConsolidatedParser().parse(Files.readAllBytes(Path.of(args[1]))));
        var normalizer = new NameNormalizer();
        List<List<NormalizedName>> names = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        Map<String, Integer> df = new HashMap<>();
        for (ListEntry e : entries) {
            List<NormalizedName> ns = new ArrayList<>();
            ns.add(normalizer.normalize(e.primaryName()));
            e.aliases().forEach(a -> ns.add(normalizer.normalize(a)));
            names.add(ns);
            labels.add(e.primaryName());
            Set<String> words = new HashSet<>();
            ns.forEach(n -> words.addAll(n.nameTokens()));
            words.forEach(w -> df.merge(w, 1, Integer::sum));
        }
        List<String> pool = new ArrayList<>();
        for (String f : FIRST) for (String l : LAST) pool.add(f + " " + l);
        pool.addAll(List.of(COMPANIES));
        ScoringRules v3 = YamlScoringRules.fromClasspath();
        for (int minEntries : new int[] {0, 150, 80, 60}) {
            var common = minEntries == 0 ? com.rased.screening.domain.CommonWords.NONE
                    : com.rased.screening.domain.CommonWords.from(df, minEntries, 0.88);
            var rules = new ScoringRules(v3.version(), v3.weights(), v3.matchThreshold(), v3.birthYearTolerance(),
                    v3.birthYearPenalty(), v3.nationalityPenalty(), v3.partialNamePenalty(), minEntries > 0 ? 0.35 : 0, common);
            var scorer = new MatchScorer(rules);
            int hits = 0;
            var sample = new StringBuilder();
            for (String p : pool) {
                NormalizedName pn = normalizer.normalize(p);
                double best = 0; String bestName = "";
                var jw = new org.apache.commons.text.similarity.JaroWinklerSimilarity();
                List<Integer> near = java.util.stream.IntStream.range(0, names.size()).parallel()
                        .filter(i -> names.get(i).stream().anyMatch(ln -> ln.nameTokens().stream()
                                .anyMatch(t -> pn.nameTokens().stream().anyMatch(q -> jw.apply(q, t) >= 0.75))))
                        .boxed().toList();
                for (int i : near) {
                    for (NormalizedName ln : names.get(i)) {
                        double s = scorer.nameScore(pn, ln);
                        if (s > best) { best = s; bestName = labels.get(i) + " / " + ln.asText(); }
                    }
                }
                if (best >= rules.matchThreshold()) {
                    hits++;
                    sample.append(String.format("   %-24s %.3f  %s%n", p, best, bestName));
                }
            }
            System.out.printf("minEntries>=%d common=%d words: %d of %d pool names hit (%.1f%%)%n",
                    minEntries, common.size(), hits, pool.size(), 100.0 * hits / pool.size());
            System.out.print(sample);
        }
    }
}
