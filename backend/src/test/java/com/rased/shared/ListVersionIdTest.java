package com.rased.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ListVersionIdTest {

    @Test
    void parse_readsBackWhatToStringWrites() {
        var id = new ListVersionId("UN_CONSOLIDATED", 118);

        assertThat(ListVersionId.parse(id.toString())).isEqualTo(id);
    }

    @Test
    void parse_refusesAnythingElse() {
        for (String bad : new String[] {"nohash", "#3", "OFAC_SDN#", "OFAC_SDN#x", "OFAC_SDN#0"}) {
            assertThatThrownBy(() -> ListVersionId.parse(bad)).as(bad).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
