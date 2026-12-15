package com.rased.screening.application;

import com.rased.screening.api.ReplayReport;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Compares a stored decision with its replay, field by field, in plain sentences. Scores are
 * compared as numbers ({@code 0.94} equals {@code 0.9400}), everything else exactly.
 */
final class ReplayComparison {

    private ReplayComparison() {}

    static List<String> differences(ReplayReport.Outcome original, ReplayReport.Outcome replayed) {
        var out = new ArrayList<String>();
        if (!original.outcome().equals(replayed.outcome())) {
            out.add("Outcome was " + original.outcome() + ", replay gives " + replayed.outcome() + ".");
        }
        if (!original.holdReasons().equals(replayed.holdReasons())) {
            out.add("Hold reasons were " + original.holdReasons() + ", replay gives " + replayed.holdReasons() + ".");
        }
        if (!sameNumber(original.riskScore(), replayed.riskScore())) {
            out.add("Risk score was " + original.riskScore().toPlainString() + ", replay gives "
                    + replayed.riskScore().setScale(4, RoundingMode.HALF_UP).toPlainString() + ".");
        }
        List<ReplayReport.Evidence> a = original.evidence();
        List<ReplayReport.Evidence> b = replayed.evidence();
        if (a.size() != b.size()) {
            out.add("Evidence had " + a.size() + " entries, replay has " + b.size() + ".");
        }
        for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
            if (!same(a.get(i), b.get(i))) {
                out.add("Evidence " + (i + 1) + " was " + describe(a.get(i)) + ", replay has " + describe(b.get(i))
                        + ".");
            }
        }
        return out;
    }

    private static boolean same(ReplayReport.Evidence x, ReplayReport.Evidence y) {
        return Objects.equals(x.party(), y.party())
                && Objects.equals(x.listVersion(), y.listVersion())
                && Objects.equals(x.entryRef(), y.entryRef())
                && Objects.equals(x.matchedName(), y.matchedName())
                && sameNumber(x.finalScore(), y.finalScore())
                && x.hit() == y.hit();
    }

    /** Scores are stored with 4 decimals ({@code numeric(5, 4)}), so the replay is rounded the same way. */
    private static boolean sameNumber(BigDecimal stored, BigDecimal replayed) {
        return stored.compareTo(replayed.setScale(4, RoundingMode.HALF_UP)) == 0;
    }

    private static String describe(ReplayReport.Evidence e) {
        return e.party() + " " + e.listVersion() + "/" + e.entryRef() + " score "
                + e.finalScore().toPlainString() + (e.hit() ? " (hit)" : "");
    }
}
