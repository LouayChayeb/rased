package com.rased.intake.adapter.in;

import com.rased.intake.domain.PaymentDraft;

/** JSON body of {@code POST /api/v1/payments}, as described in {@code api/openapi.yaml}. */
record PaymentRequest(
        String endToEndId,
        PartyJson debtor,
        PartyJson creditor,
        MoneyJson instructedAmount,
        String remittanceInformation,
        String channel,
        String requestedExecutionDate) {

    record PartyJson(
            String name, String account, String country, String customerId, Integer birthYear, String nationality) {}

    record MoneyJson(String amount, String currency) {}

    PaymentDraft toDraft() {
        return new PaymentDraft(
                endToEndId,
                party(debtor),
                party(creditor),
                instructedAmount == null
                        ? null
                        : new PaymentDraft.MoneyDraft(instructedAmount.amount(), instructedAmount.currency()),
                remittanceInformation,
                channel,
                requestedExecutionDate);
    }

    private static PaymentDraft.PartyDraft party(PartyJson p) {
        return p == null
                ? null
                : new PaymentDraft.PartyDraft(
                        p.name(), p.account(), p.country(), p.customerId(), p.birthYear(), p.nationality());
    }
}
