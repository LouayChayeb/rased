package com.rased.screening;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.rased.ElasticsearchTestcontainer;
import com.rased.PostgresTestcontainer;
import com.rased.lists.application.ListRefreshService;
import com.rased.lists.domain.ListSource;
import com.rased.lists.port.ListFileFetcher;
import com.rased.lists.port.ListFileFetcher.FetchedFile;
import com.rased.screening.api.ScreeningApi;
import com.rased.screening.api.ScreeningRequest;
import com.rased.screening.api.ScreeningRequest.PartyToScreen;
import com.rased.screening.api.ScreeningResult;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.elasticsearch.ElasticsearchContainer;

/**
 * TC-13 / TC-30 (AC-US-11.1, AC-US-11.3): with the real Elasticsearch container stopped, every
 * payment is held with SCREENING_UNAVAILABLE, none passes, and once the circuit is open the
 * answer comes without waiting for a timeout. Names already searched in the same list version are
 * the exception: their candidates are remembered, so they are still checked, not held.
 *
 * <p>The context is thrown away afterwards, because its Elasticsearch is stopped.
 */
@SpringBootTest(properties = "rased.screening.search-timeout=500ms")
@ActiveProfiles("test")
@Import({PostgresTestcontainer.class, ElasticsearchTestcontainer.class})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class FailClosedIT {

    private static final int PAYMENTS = 26;

    @Autowired
    ScreeningApi screening;

    @Autowired
    ListRefreshService refresh;

    @Autowired
    ElasticsearchContainer elasticsearch;

    @MockitoBean
    ListFileFetcher fetcher;

    @Test
    void elasticsearchStopped_everyPaymentIsHeld_andTheOpenCircuitAnswersFast() throws IOException {
        when(fetcher.fetch(ListSource.OFAC_SDN))
                .thenReturn(new FetchedFile(read("ofac-sdn-sample.xml"), "https://example.test/SDN.XML"));
        refresh.refresh(ListSource.OFAC_SDN);
        assertThat(screen("Karim Mansour", "Youssef Gharbi").outcome())
                .as("works while Elasticsearch is up")
                .isEqualTo(ScreeningResult.Outcome.PASS);

        elasticsearch.stop();

        // New names each time: a name already searched in this list version is answered from
        // memory (CachingCandidateSearch), which needs no Elasticsearch and is checked below.
        var results = new ArrayList<ScreeningResult>();
        for (int i = 0; i < PAYMENTS; i++) {
            results.add(screen("Karim Mansour" + LETTERS[i], "Youssef Gharbi" + LETTERS[i]));
        }
        assertThat(results).allSatisfy(r -> {
            assertThat(r.outcome()).isEqualTo(ScreeningResult.Outcome.HOLD);
            assertThat(r.holdReasons()).containsExactly("SCREENING_UNAVAILABLE");
            assertThat(r.listVersions()).singleElement().asString().startsWith("OFAC_SDN#");
        });

        long start = System.nanoTime();
        screen("Karim Mansourz", "Sami Jaziri");
        assertThat(Duration.ofNanos(System.nanoTime() - start))
                .as("open circuit: no waiting for the 500 ms timeout")
                .isLessThan(Duration.ofMillis(400));

        assertThat(screen("Karim Mansour", "Youssef Gharbi").outcome())
                .as("names already searched in this list version are still checked, from memory")
                .isEqualTo(ScreeningResult.Outcome.PASS);
    }

    /** Appended to names so each payment has names never searched before. */
    private static final String[] LETTERS = "abcdefghijklmnopqrstuvwxyz".split("");

    private ScreeningResult screen(String debtor, String creditor) {
        return screening.screen(new ScreeningRequest(
                UUID.randomUUID(), PartyToScreen.named(debtor), PartyToScreen.named(creditor), TestActivity.quiet()));
    }

    private static byte[] read(String name) throws IOException {
        try (InputStream in = FailClosedIT.class.getResourceAsStream("/lists/" + name)) {
            return in.readAllBytes();
        }
    }
}
