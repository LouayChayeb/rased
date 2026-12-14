package com.rased.intake.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.intake.domain.PaymentDraft.MoneyDraft;
import com.rased.intake.domain.PaymentDraft.PartyDraft;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** TC-08 (AC-US-05.2, FR-INT-04): invalid payments are rejected with every problem listed. */
public class PaymentValidatorTest {

    private final PaymentValidator validator = new PaymentValidator();

    public static PaymentDraft valid() {
        return new PaymentDraft(
                "E2E-2026-000123",
                new PartyDraft("Mohamed Ben Ali", "TN5904018104004942712345", "TN", "C-1001", null, null),
                new PartyDraft("Acme Trading SARL", "AE070331234567890123456", "AE", null, null, null),
                new MoneyDraft("4900.000", "TND"),
                "Invoice 2026-17",
                "TRANSFER",
                "2026-03-03");
    }

    private static PaymentDraft withCreditor(PartyDraft creditor) {
        PaymentDraft v = valid();
        return new PaymentDraft(
                v.endToEndId(),
                v.debtor(),
                creditor,
                v.instructedAmount(),
                v.remittanceInformation(),
                v.channel(),
                v.requestedExecutionDate());
    }

    private static PaymentDraft withAmount(String amount, String currency) {
        PaymentDraft v = valid();
        return new PaymentDraft(
                v.endToEndId(),
                v.debtor(),
                v.creditor(),
                new MoneyDraft(amount, currency),
                v.remittanceInformation(),
                v.channel(),
                v.requestedExecutionDate());
    }

    @Test
    void validPayment_hasNoErrors_andBecomesAPayment() {
        assertThat(validator.validate(valid())).isEmpty();

        Payment p = validator.toPayment(valid(), UUID.randomUUID(), "key-12345678", Instant.EPOCH);

        assertThat(p.instructedAmount().amount()).isEqualByComparingTo("4900");
        assertThat(p.instructedAmount().currency().getCurrencyCode()).isEqualTo("TND");
        assertThat(p.channel()).isEqualTo(Channel.TRANSFER);
    }

    @Test
    void missingCreditorName_isRejected() { // AC-US-05.2
        var creditor = new PartyDraft("  ", "AE070331234567890123456", "AE", null, null, null);

        assertThat(validator.validate(withCreditor(creditor)))
                .containsExactly(new FieldError("creditor.name", "is required"));
    }

    @Test
    void negativeOrZeroAmount_isRejected() { // AC-US-05.2
        assertThat(validator.validate(withAmount("-10.000", "TND")))
                .extracting(FieldError::field)
                .containsExactly("instructedAmount.amount");
        assertThat(validator.validate(withAmount("0.000", "TND")))
                .containsExactly(new FieldError("instructedAmount.amount", "must be greater than 0"));
    }

    @Test
    void unknownCurrency_andTooManyDecimals_areRejected() {
        assertThat(validator.validate(withAmount("10", "XYZ")))
                .extracting(FieldError::field)
                .containsExactly("instructedAmount.currency");
        assertThat(validator.validate(withAmount("10.001", "EUR")))
                .extracting(FieldError::message)
                .containsExactly("has more decimals than EUR allows (2)");
        assertThat(validator.validate(withAmount("10.001", "TND"))).isEmpty();
        assertThat(validator.validate(withAmount("1e3", "TND"))).hasSize(1);
    }

    @Test
    void everyProblem_isListed_atOnce() {
        var draft = new PaymentDraft(null, null, null, null, "x".repeat(141), "CASH", "03/03/2026");

        assertThat(validator.validate(draft))
                .extracting(FieldError::field)
                .containsExactly(
                        "endToEndId",
                        "debtor",
                        "creditor",
                        "instructedAmount",
                        "remittanceInformation",
                        "channel",
                        "requestedExecutionDate");
    }

    @Test
    void countries_mustBeIsoCodes() {
        var creditor = new PartyDraft("Acme", "AE07", "UAE", null, 1850, "ae");

        assertThat(validator.validate(withCreditor(creditor)))
                .extracting(FieldError::field)
                .containsExactly("creditor.country", "creditor.birthYear", "creditor.nationality");
    }

    @Test
    void errorMessages_neverRepeatTheValue() {
        var creditor = new PartyDraft("N".repeat(200), "ACC-SECRET-123", "TN", null, null, null);

        assertThat(validator.validate(withCreditor(creditor)))
                .allSatisfy(e -> assertThat(e.message()).doesNotContain("NNNN", "SECRET"));
    }
}
