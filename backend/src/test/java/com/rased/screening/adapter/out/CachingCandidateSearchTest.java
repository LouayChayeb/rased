package com.rased.screening.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rased.lists.api.PublishedListVersion;
import com.rased.screening.domain.Candidate;
import com.rased.screening.port.CandidateSearch;
import com.rased.shared.ListVersionId;
import com.rased.shared.name.NameNormalizer;
import com.rased.shared.name.NormalizedName;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class CachingCandidateSearchTest {

    private static final PublishedListVersion V1 = new PublishedListVersion(new ListVersionId("OFAC_SDN", 1), "i1");
    private static final PublishedListVersion V2 = new PublishedListVersion(new ListVersionId("OFAC_SDN", 2), "i2");

    private final NameNormalizer normalizer = new NameNormalizer();
    private final AtomicInteger calls = new AtomicInteger();
    private boolean failing;

    private final CandidateSearch elasticsearch = (name, versions, limit) -> {
        calls.incrementAndGet();
        if (failing) {
            throw new IllegalStateException("down");
        }
        return List.of(new Candidate(
                versions.getFirst().id(), "SDN-" + calls.get(), List.of(name), Optional.empty(), Set.of()));
    };

    private final CachingCandidateSearch cached =
            new CachingCandidateSearch(elasticsearch, 100, new SimpleMeterRegistry());

    private NormalizedName name(String n) {
        return normalizer.normalize(n);
    }

    @Test
    void sameNameAndVersion_isSearchedOnce_andGetsTheSameAnswer() {
        var first = cached.search(name("Sami Trabelsi"), List.of(V1), 10);
        var again = cached.search(name("TRABELSI, Sami"), List.of(V1), 10);

        assertThat(again).isEqualTo(first);
        assertThat(calls).hasValue(1);
    }

    @Test
    void aNewListVersion_isSearchedAfresh() {
        cached.search(name("Sami Trabelsi"), List.of(V1), 10);
        cached.search(name("Sami Trabelsi"), List.of(V2), 10);

        assertThat(calls).hasValue(2);
    }

    @Test
    void aFailedSearch_isNotRemembered() {
        failing = true;
        assertThatThrownBy(() -> cached.search(name("Sami Trabelsi"), List.of(V1), 10))
                .isInstanceOf(IllegalStateException.class);

        failing = false;
        assertThat(cached.search(name("Sami Trabelsi"), List.of(V1), 10)).hasSize(1);
        assertThat(calls).hasValue(2);
    }
}
