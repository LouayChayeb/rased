package com.rased.screening.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rased.shared.ListVersionId;
import org.junit.jupiter.api.Test;

class ElasticsearchCandidateSearchTest {

    @Test
    void listVersionField_readsBack() {
        assertThat(ElasticsearchCandidateSearch.parseVersion("UN_CONSOLIDATED#118"))
                .isEqualTo(new ListVersionId("UN_CONSOLIDATED", 118));
        assertThatThrownBy(() -> ElasticsearchCandidateSearch.parseVersion("nohash"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void textArray_quotesEveryValue() {
        assertThat(JdbcDecisionStore.textArray(java.util.List.of("a", "b\"c"))).isEqualTo("{\"a\",\"b\\\"c\"}");
    }
}
