package com.rased.cases.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReviewCaseTest {

    @Test
    void newCase_isOpen() {
        var c = ReviewCase.open(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                new BigDecimal("0.7"),
                List.of("X"),
                Instant.EPOCH);

        assertThat(c.status()).isEqualTo(CaseStatus.OPEN);
        assertThat(c.status().isOpen()).isTrue();
    }

    @Test
    void caseWithoutReason_orRiskOutsideZeroToOne_isRefused() {
        assertThatThrownBy(() -> ReviewCase.open(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        BigDecimal.ONE,
                        List.of(),
                        Instant.EPOCH))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ReviewCase.open(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        new BigDecimal("1.01"),
                        List.of("X"),
                        Instant.EPOCH))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void onlyOpenAndInReview_stillNeedWork() {
        assertThat(CaseStatus.values())
                .filteredOn(CaseStatus::isOpen)
                .containsExactly(CaseStatus.OPEN, CaseStatus.IN_REVIEW);
    }
}
