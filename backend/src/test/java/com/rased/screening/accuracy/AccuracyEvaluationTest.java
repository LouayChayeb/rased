package com.rased.screening.accuracy;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.screening.adapter.out.YamlScoringRules;
import com.rased.screening.domain.MatchScorer;
import com.rased.shared.name.NameNormalizer;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * TC-14, the accuracy job (US-12, FR-SCR-06): scores every labelled pair, computes precision and
 * recall for each threshold from 0.50 to 1.00, writes the curve, and fails if recall or precision
 * at the configured threshold is below the gate.
 *
 * <ul>
 *   <li><b>Recall</b>: of all true matches, the share we flag. Missing a sanctioned person is the
 *       worst error, so recall must stay at or above 98%.
 *   <li><b>Precision</b>: of everything we flag, the share that is a true match. Low precision
 *       floods analysts with false alerts.
 * </ul>
 *
 * <p>Tagged {@code accuracy}: it runs in its own CI job ({@code ./mvnw test -Daccuracy}), not in
 * the normal unit-test run. Output in {@code target/accuracy/}: {@code curve.csv}, {@code
 * summary.md}.
 */
@Tag("accuracy")
class AccuracyEvaluationTest {

    private static final Path OUT = Path.of("target/accuracy");

    private final NameNormalizer normalizer = new NameNormalizer();
    private final MatchScorer scorer = new MatchScorer(YamlScoringRules.fromClasspath());

    record Point(double threshold, int tp, int fp, int fn, int tn) {
        double precision() {
            return tp + fp == 0 ? 1.0 : (double) tp / (tp + fp);
        }

        double recall() {
            return tp + fn == 0 ? 1.0 : (double) tp / (tp + fn);
        }
    }

    record Scored(LabelledSet.Row row, double score) {}

    @Test
    void recallAndPrecision_atConfiguredThreshold_meetTheGate() throws IOException {
        Map<String, Object> config = thresholds();
        double threshold = scorer.rules().matchThreshold();
        double minRecall = ((Number) config.get("min-recall")).doubleValue();
        double minPrecision = ((Number) config.get("min-precision")).doubleValue();

        List<Scored> scored = LabelledSet.load().stream()
                .map(r -> new Scored(
                        r, scorer.nameScore(normalizer.normalize(r.nameA()), normalizer.normalize(r.nameB()))))
                .toList();
        List<Point> curve = new ArrayList<>();
        for (int t = 50; t <= 100; t++) {
            curve.add(at(scored, t / 100.0));
        }
        Point chosen = at(scored, threshold);
        writeReports(config, scored, curve, chosen);

        assertThat(chosen.recall())
                .as("recall at threshold %.2f (see target/accuracy/summary.md)", threshold)
                .isGreaterThanOrEqualTo(minRecall);
        assertThat(chosen.precision())
                .as("precision at threshold %.2f (see target/accuracy/summary.md)", threshold)
                .isGreaterThanOrEqualTo(minPrecision);
    }

    private static Point at(List<Scored> scored, double threshold) {
        int tp = 0;
        int fp = 0;
        int fn = 0;
        int tn = 0;
        for (Scored s : scored) {
            boolean flagged = s.score() >= threshold;
            if (s.row().match()) {
                if (flagged) {
                    tp++;
                } else {
                    fn++;
                }
            } else if (flagged) {
                fp++;
            } else {
                tn++;
            }
        }
        return new Point(threshold, tp, fp, fn, tn);
    }

    private static void writeReports(Map<String, Object> config, List<Scored> scored, List<Point> curve, Point chosen)
            throws IOException {
        Files.createDirectories(OUT);
        var csv = new StringBuilder("threshold,precision,recall,tp,fp,fn,tn\n");
        for (Point p : curve) {
            csv.append(String.format(
                    Locale.ROOT,
                    "%.2f,%.4f,%.4f,%d,%d,%d,%d%n",
                    p.threshold(),
                    p.precision(),
                    p.recall(),
                    p.tp(),
                    p.fp(),
                    p.fn(),
                    p.tn()));
        }
        Files.writeString(OUT.resolve("curve.csv"), csv, StandardCharsets.UTF_8);

        var md = new StringBuilder("## Name matching accuracy\n\n");
        md.append(String.format(
                Locale.ROOT,
                "Labelled set: %d pairs (synthetic). Config: `%s`, threshold **%.2f**.%n%n",
                scored.size(),
                config.get("version"),
                chosen.threshold()));
        md.append(String.format(
                Locale.ROOT,
                "**At %.2f: recall %.1f%%, precision %.1f%%** (TP %d, FP %d, FN %d, TN %d)%n%n",
                chosen.threshold(),
                chosen.recall() * 100,
                chosen.precision() * 100,
                chosen.tp(),
                chosen.fp(),
                chosen.fn(),
                chosen.tn()));
        md.append("| Threshold | Precision | Recall |\n|---|---|---|\n");
        for (Point p : curve) {
            if (Math.round(p.threshold() * 100) % 5 == 0) {
                md.append(String.format(
                        Locale.ROOT,
                        "| %.2f | %.1f%% | %.1f%% |%n",
                        p.threshold(),
                        p.precision() * 100,
                        p.recall() * 100));
            }
        }
        md.append("\n### Errors at the chosen threshold, by kind of pair\n\n| Kind | Pairs | Wrong |\n|---|---|---|\n");
        Map<String, int[]> byKind = new TreeMap<>();
        for (Scored s : scored) {
            int[] c = byKind.computeIfAbsent(s.row().kind(), k -> new int[2]);
            c[0]++;
            if ((s.score() >= chosen.threshold()) != s.row().match()) {
                c[1]++;
            }
        }
        byKind.forEach((kind, c) -> md.append("| ")
                .append(kind)
                .append(" | ")
                .append(c[0])
                .append(" | ")
                .append(c[1])
                .append(" |\n"));
        Files.writeString(OUT.resolve("summary.md"), md, StandardCharsets.UTF_8);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> thresholds() throws IOException {
        try (InputStream in = AccuracyEvaluationTest.class.getResourceAsStream("/screening/thresholds.yaml")) {
            return new Yaml().loadAs(in, Map.class);
        }
    }
}
