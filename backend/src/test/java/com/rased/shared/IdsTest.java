package com.rased.shared;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.SecureRandom;
import java.util.HashSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class IdsTest {

    @Test
    void isAVersion7Uuid_withTheIetfVariant() {
        UUID id = Ids.newId();

        assertThat(id.version()).isEqualTo(7);
        assertThat(id.variant()).isEqualTo(2);
    }

    @Test
    void carriesTheTime_inItsFirst48Bits() {
        long millis = 1_766_188_800_000L; // 2025-12-20T00:00:00Z
        UUID id = Ids.at(millis, new SecureRandom());

        assertThat(id.getMostSignificantBits() >>> 16).isEqualTo(millis);
    }

    @Test
    void laterIds_sortAfterEarlierOnes() {
        UUID earlier = Ids.at(1_000L, new SecureRandom());
        UUID later = Ids.at(2_000L, new SecureRandom());

        assertThat(earlier.toString()).isLessThan(later.toString());
    }

    @Test
    void manyThreads_neverGetTheSameId() {
        var seen = ConcurrentHashMap.<UUID>newKeySet();
        IntStream.range(0, 200_000).parallel().forEach(i -> seen.add(Ids.newId()));

        assertThat(seen).hasSize(200_000);
    }

    @Test
    void textForm_isAStandardUuid() {
        var ids = new HashSet<UUID>();
        for (int i = 0; i < 1000; i++) {
            UUID id = Ids.newId();
            assertThat(UUID.fromString(id.toString())).isEqualTo(id);
            ids.add(id);
        }
        assertThat(ids).hasSize(1000);
    }
}
