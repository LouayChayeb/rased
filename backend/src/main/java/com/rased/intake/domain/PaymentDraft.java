package com.rased.intake.domain;

/**
 * A payment exactly as received, before validation: every field may be missing ({@code null}) or
 * wrong. {@link PaymentValidator} turns it into a {@link Payment} or a list of field errors.
 */
public record PaymentDraft(
        String endToEndId,
        PartyDraft debtor,
        PartyDraft creditor,
        MoneyDraft instructedAmount,
        String remittanceInformation,
        String channel,
        String requestedExecutionDate) {

    public record PartyDraft(
            String name, String account, String country, String customerId, Integer birthYear, String nationality) {}

    public record MoneyDraft(String amount, String currency) {}
}
