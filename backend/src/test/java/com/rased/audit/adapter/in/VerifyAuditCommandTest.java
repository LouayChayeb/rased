package com.rased.audit.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.audit.application.ChainVerifier;
import com.rased.audit.domain.ChainCheck;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

class VerifyAuditCommandTest {

    private final ByteArrayOutputStream printed = new ByteArrayOutputStream();

    private VerifyAuditCommand command(ChainVerifier.Result result) {
        return new VerifyAuditCommand(() -> result, new PrintStream(printed, true, StandardCharsets.UTF_8));
    }

    private String output() {
        return printed.toString(StandardCharsets.UTF_8);
    }

    @Test
    void anIntactChain_exitsZero() {
        var cmd =
                command(new ChainVerifier.Result(true, 1834, Optional.empty(), Optional.empty(), Optional.of("ab12")));

        cmd.run(new DefaultApplicationArguments("verify-audit"));

        assertThat(cmd.getExitCode()).isEqualTo(VerifyAuditCommand.VALID);
        assertThat(output()).contains("Audit chain: VALID", "entries checked: 1834", "last good hash:  ab12");
    }

    @Test
    void aBrokenChain_exitsOne_andSaysWhere() {
        var cmd = command(new ChainVerifier.Result(
                false, 41, Optional.of(42L), Optional.of(ChainCheck.Problem.CONTENT_CHANGED), Optional.of("cd34")));

        cmd.run(new DefaultApplicationArguments("verify-audit"));

        assertThat(cmd.getExitCode()).isEqualTo(VerifyAuditCommand.BROKEN);
        assertThat(output()).contains("Audit chain: BROKEN", "first broken at: entry 42", "CONTENT_CHANGED");
    }

    @Test
    void asAServer_itDoesNothing() {
        var cmd = command(new ChainVerifier.Result(false, 0, Optional.empty(), Optional.empty(), Optional.empty()));

        cmd.run(new DefaultApplicationArguments());
        cmd.run(new DefaultApplicationArguments("replay", "--decision=x"));

        assertThat(cmd.getExitCode()).isZero();
        assertThat(output()).isEmpty();
    }
}
