package com.rased.audit.adapter.in;

import com.rased.RasedApplication;
import com.rased.audit.application.ReplayService;
import com.rased.audit.application.ReplayService.Replay;
import com.rased.intake.api.PaymentDetails;
import com.rased.screening.api.ReplayReport;
import com.rased.screening.api.RuleHitDetails;
import java.io.PrintStream;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.stereotype.Component;

/**
 * {@code java -jar rased.jar replay --decision <id>} (US-25, AC-US-25.1): prints the payment's
 * inputs, the recorded versions, the evidence before and after, and {@code IDENTICAL}, {@code
 * DIFFERENT} or {@code NOT_REPLAYABLE}. Does nothing when the app is started as a server.
 *
 * <p>The output holds the screened names, like the case screen: it is for an admin's terminal, not
 * for a log file.
 */
@Component
class ReplayCommand implements ApplicationRunner, ExitCodeGenerator {

    static final int IDENTICAL = 0;
    static final int DIFFERENT = 1;
    static final int NOT_REPLAYABLE = 2;
    static final int USAGE = 3;

    private final ReplayService replays;
    private final PrintStream out;
    private int exitCode = IDENTICAL;

    @Autowired
    ReplayCommand(ReplayService replays) {
        this(replays, System.out);
    }

    ReplayCommand(ReplayService replays, PrintStream out) {
        this.replays = replays;
        this.out = out;
    }

    @Override
    public void run(ApplicationArguments args) {
        List<String> words = args.getNonOptionArgs();
        if (words.isEmpty() || !RasedApplication.REPLAY.equals(words.getFirst())) {
            return;
        }
        exitCode = execute(args.getOptionValues("decision"));
    }

    int execute(List<String> decision) {
        if (decision == null || decision.size() != 1) {
            out.println("Usage: java -jar rased.jar replay --decision <decision id>");
            return USAGE;
        }
        UUID id;
        try {
            id = UUID.fromString(decision.getFirst());
        } catch (IllegalArgumentException e) {
            out.println("Not a decision id: " + decision.getFirst());
            return USAGE;
        }
        Optional<Replay> replay = replays.replay(id);
        if (replay.isEmpty()) {
            out.println("No decision " + id + ".");
            return USAGE;
        }
        print(replay.get());
        return switch (replay.get().report().status()) {
            case IDENTICAL -> IDENTICAL;
            case DIFFERENT -> DIFFERENT;
            case NOT_REPLAYABLE -> NOT_REPLAYABLE;
        };
    }

    @Override
    public int getExitCode() {
        return exitCode;
    }

    private void print(Replay r) {
        ReplayReport report = r.report();
        PaymentDetails p = r.payment();
        out.println("Replay of decision " + report.decisionId() + " (payment " + report.paymentId() + ", decided "
                + r.decision().decidedAt() + ")");
        out.println();
        out.println("Inputs");
        out.println("  debtor:    " + party(p.debtor()));
        out.println("  creditor:  " + party(p.creditor()));
        out.println("  amount:    " + p.amount().toPlainString() + " " + p.currency() + " by " + p.channel()
                + ", received " + p.receivedAt());
        out.println();
        out.println("Versions");
        out.println("  lists:       " + String.join(", ", report.listVersions()));
        out.println("  scoring:     " + report.ruleVersion());
        out.println("  behaviour:   " + report.monitoringVersion());
        out.println("  model:       " + report.modelVersion());
        if (!report.ruleHits().isEmpty()) {
            out.println();
            out.println("Behaviour rule hits (as stored)");
            for (RuleHitDetails h : report.ruleHits()) {
                out.println("  " + h.rule() + ": " + h.detail());
            }
        }
        out.println();
        outcome("Original", report.original());
        report.replayed().ifPresent(o -> outcome("Replayed", o));
        if (!report.differences().isEmpty()) {
            out.println("Differences");
            report.differences().forEach(d -> out.println("  " + d));
            out.println();
        }
        out.println(report.note());
        out.println();
        out.println(report.status().name());
    }

    private void outcome(String title, ReplayReport.Outcome o) {
        out.println(title + ": " + o.outcome() + (o.holdReasons().isEmpty() ? "" : " " + o.holdReasons()) + ", risk "
                + o.riskScore().toPlainString());
        for (ReplayReport.Evidence e : o.evidence()) {
            out.println("  " + e.party() + "  " + e.listVersion() + "  " + e.entryRef() + "  \"" + e.matchedName()
                    + "\"  " + e.finalScore().toPlainString() + (e.hit() ? "  hit" : ""));
        }
        out.println();
    }

    private static String party(PaymentDetails.Party p) {
        var text = new StringBuilder(p.name())
                .append(" (")
                .append(p.accountMasked())
                .append(", ")
                .append(p.country());
        p.birthYear().ifPresent(y -> text.append(", born ").append(y));
        p.nationality().ifPresent(n -> text.append(", ").append(n));
        return text.append(")").toString();
    }
}
