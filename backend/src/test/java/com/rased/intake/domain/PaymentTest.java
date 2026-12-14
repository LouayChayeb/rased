package com.rased.intake.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.intake.domain.PaymentDraft.MoneyDraft;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PaymentTest {

    private final PaymentValidator validator = new PaymentValidator();

    private Payment payment(PaymentDraft d) {
        return validator.toPayment(d, UUID.randomUUID(), "key-12345678", Instant.now());
    }

    @Test
    void bodyHash_ignoresRasedsOwnFields_andTrailingZeros() {
        PaymentDraft d = PaymentValidatorTest.valid();
        PaymentDraft sameAmount = new PaymentDraft(
                d.endToEndId(),
                d.debtor(),
                d.creditor(),
                new MoneyDraft("4900", "TND"),
                d.remittanceInformation(),
                d.channel(),
                d.requestedExecutionDate());

        assertThat(payment(d).bodyHash())
                .isEqualTo(payment(d).bodyHash())
                .isEqualTo(payment(sameAmount).bodyHash());
    }

    @Test
    void bodyHash_changesWithAnyField() {
        PaymentDraft d = PaymentValidatorTest.valid();
        PaymentDraft otherAmount = new PaymentDraft(
                d.endToEndId(),
                d.debtor(),
                d.creditor(),
                new MoneyDraft("4900.001", "TND"),
                d.remittanceInformation(),
                d.channel(),
                d.requestedExecutionDate());

        assertThat(payment(otherAmount).bodyHash()).isNotEqualTo(payment(d).bodyHash());
        assertThat(payment(d).bodyHash()).hasSize(64);
    }

    @Test
    void accountMask_keepsFirstAndLastFour() {
        assertThat(AccountMask.mask("TN5904018104004942712345")).isEqualTo("TN59****************2345");
        assertThat(AccountMask.mask("TN59 0401 8104")).isEqualTo("TN59****8104");
        assertThat(AccountMask.mask("12345")).isEqualTo("***45");
    }
}
