package com.rased.assistant.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class JdbcInteractionLogTest {

    @Test
    void arrayElementsAreQuotedSoCommasAndQuotesStayInside() {
        assertThat(JdbcInteractionLog.arrayLiteral(List.of())).isEqualTo("{}");
        assertThat(JdbcInteractionLog.arrayLiteral(List.of("corpus/a.md#4.2", "x,\"y\"\\z")))
                .isEqualTo("{\"corpus/a.md#4.2\",\"x,\\\"y\\\"\\\\z\"}");
    }
}
