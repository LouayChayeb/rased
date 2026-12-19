package com.rased.audit.adapter.in;

import com.rased.RasedApplication;
import com.rased.audit.application.ChainVerifier;
import java.io.PrintStream;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.stereotype.Component;

/**
 * {@code java -jar rased.jar verify-audit} (FR-AUD-02, TC-40): checks the whole audit hash chain,
 * prints the result and exits 0 when it is intact, 1 when it is not. The same check as the nightly
 * job and the admin screen's button, for a terminal: after restoring a backup, for example, with no
 * login needed. Does nothing when the app is started as a server.
 */
@Component
class VerifyAuditCommand implements ApplicationRunner, ExitCodeGenerator {

    static final int VALID = 0;
    static final int BROKEN = 1;

    private final Supplier<ChainVerifier.Result> verify;
    private final PrintStream out;
    private int exitCode = VALID;

    @Autowired
    VerifyAuditCommand(ChainVerifier verifier) {
        this(verifier::verify, System.out);
    }

    VerifyAuditCommand(Supplier<ChainVerifier.Result> verify, PrintStream out) {
        this.verify = verify;
        this.out = out;
    }

    @Override
    public void run(ApplicationArguments args) {
        List<String> words = args.getNonOptionArgs();
        if (words.isEmpty() || !RasedApplication.VERIFY_AUDIT.equals(words.getFirst())) {
            return;
        }
        exitCode = execute();
    }

    int execute() {
        ChainVerifier.Result r = verify.get();
        out.println("Audit chain: " + (r.valid() ? "VALID" : "BROKEN"));
        out.println("  entries checked: " + r.checked());
        r.lastHash().ifPresent(h -> out.println("  last good hash:  " + h));
        r.firstBrokenSeq().ifPresent(seq -> out.println("  first broken at: entry " + seq));
        r.problem().ifPresent(p -> out.println("  problem:         " + p));
        return r.valid() ? VALID : BROKEN;
    }

    @Override
    public int getExitCode() {
        return exitCode;
    }
}
