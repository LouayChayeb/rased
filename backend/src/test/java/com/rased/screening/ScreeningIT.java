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
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * TC-11/TC-12 end to end against real PostgreSQL and Elasticsearch: lists are downloaded (from the
 * test sample files), indexed and published, then payments are screened against them.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import({PostgresTestcontainer.class, ElasticsearchTestcontainer.class})
class ScreeningIT {

    @Autowired
    ScreeningApi screening;

    @Autowired
    ListRefreshService refresh;

    @Autowired
    JdbcClient jdbc;

    @MockitoBean
    ListFileFetcher fetcher;

    @BeforeEach
    void publishLists() throws IOException {
        when(fetcher.fetch(ListSource.OFAC_SDN))
                .thenReturn(new FetchedFile(read("ofac-sdn-sample.xml"), "https://example.test/SDN.XML"));
        when(fetcher.fetch(ListSource.UN_CONSOLIDATED))
                .thenReturn(new FetchedFile(read("un-consolidated-sample.xml"), "https://example.test/un.xml"));
        refresh.refresh(ListSource.OFAC_SDN);
        refresh.refresh(ListSource.UN_CONSOLIDATED);
    }

    @Test
    void arabicSpellingOfAListedName_isHeld_withEvidence() {
        var request = new ScreeningRequest(
                UUID.randomUUID(), PartyToScreen.named("Karim Mansour"), PartyToScreen.named("محمد بن علي تستمان"));

        ScreeningResult result = screening.screen(request);

        assertThat(result.outcome()).isEqualTo(ScreeningResult.Outcome.HOLD);
        assertThat(result.holdReasons()).containsExactly("SANCTIONS_MATCH");
        assertThat(result.listVersions()).containsExactlyInAnyOrder("OFAC_SDN#1", "UN_CONSOLIDATED#1");
        assertThat(result.ruleVersion()).startsWith("thresholds-v");
        assertThat(jdbc.sql("select count(*) from decision_evidence where decision_id = ? and hit"
                                + " and list_entry_ref = '900001' and party = 'CREDITOR'")
                        .param(result.decisionId())
                        .query(Long.class)
                        .single())
                .isEqualTo(1);
        assertThat(screening.decisionFor(request.paymentId())).contains(result);
    }

    @Test
    void unlistedNames_pass() {
        var request = new ScreeningRequest(
                UUID.randomUUID(), PartyToScreen.named("Karim Mansour"), PartyToScreen.named("Youssef Gharbi"));

        ScreeningResult result = screening.screen(request);

        assertThat(result.outcome()).isEqualTo(ScreeningResult.Outcome.PASS);
        assertThat(screening.decisionFor(UUID.randomUUID())).isEqualTo(Optional.empty());
    }

    private static byte[] read(String name) throws IOException {
        try (InputStream in = ScreeningIT.class.getResourceAsStream("/lists/" + name)) {
            return in.readAllBytes();
        }
    }
}
