package com.rased.assistant.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** A held case with a name hit and a rule hit, for prompt and guard tests. */
public final class AssistantFixtures {

    public static final UUID CASE_ID = UUID.fromString("0193a0c3-0000-7000-8000-000000000001");

    private AssistantFixtures() {}

    public static CaseFacts heldCase(String reference, Optional<String> message) {
        return new CaseFacts(
                CASE_ID,
                "IN_REVIEW",
                new BigDecimal("0.9340"),
                List.of("SANCTIONS_MATCH", "STRUCTURING"),
                "lists OFAC_SDN#14, UN_CONSOLIDATED#118; thresholds thresholds-v2; rules rules-v1",
                List.of(new CaseFacts.NameEvidence(
                        "CREDITOR",
                        "OFAC_SDN#14",
                        "900001",
                        "mohamed ali testman",
                        3,
                        3,
                        "jaro-winkler 0.9600, phonetic 1.0000",
                        new BigDecimal("0.9340"),
                        true,
                        List.of())),
                List.of(new CaseFacts.RuleHit(
                        "STRUCTURING", "4 payments between 4,500 and 5,000 TND within 60 minutes")),
                Optional.of(new CaseFacts.Payment(
                        new BigDecimal("4900.000"),
                        "TND",
                        "TRANSFER",
                        reference,
                        message,
                        new CaseFacts.Party("Sami Ben Salah", "TN59 •••• 2345", "TN"),
                        new CaseFacts.Party("Mohamed Ali Testman", "AE07 •••• 8811", "AE"))));
    }

    public static Source policy42() {
        return new Source(
                UUID.randomUUID(),
                "corpus/screening-policy.md",
                "4.2",
                "Name match hold",
                "A final score at or above 0.66 is a hit and the payment is held with the reason SANCTIONS_MATCH.",
                "8c78a33e7a89d1b97890473e6a9eaff00a3e8e7a76851aa5196906fe518d54c3",
                0.1);
    }
}
