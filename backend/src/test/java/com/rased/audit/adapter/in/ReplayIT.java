package com.rased.audit.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import com.rased.ElasticsearchTestcontainer;
import com.rased.PostgresTestcontainer;
import com.rased.audit.application.ReplayService;
import com.rased.lists.application.ListRefreshService;
import com.rased.lists.domain.ListSource;
import com.rased.lists.port.ListFileFetcher;
import com.rased.lists.port.ListFileFetcher.FetchedFile;
import com.rased.screening.api.ReplayReport;
import com.rased.screening.api.ScreeningApi;
import com.rased.screening.api.ScreeningRequest;
import com.rased.screening.api.ScreeningRequest.PartyToScreen;
import com.rased.screening.api.ScreeningResult;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * TC-28 and TC-35 (AC-US-25.1, AC-US-25.2) against real PostgreSQL and Elasticsearch: a payment
 * held on 3 March against OFAC version N is replayed after version N+1 removed the listed person.
 * The replay uses version N, not the current one, and gives {@code IDENTICAL}; it still does when
 * Elasticsearch has lost version N's index, which is rebuilt from PostgreSQL.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import({PostgresTestcontainer.class, ElasticsearchTestcontainer.class})
class ReplayIT {

    private static final String LISTED = "محمد بن علي تستمان";

    @Autowired
    ScreeningApi screening;

    @Autowired
    ReplayService replays;

    @Autowired
    ListRefreshService refresh;

    @Autowired
    ElasticsearchClient elasticsearch;

    @Autowired
    JdbcClient jdbc;

    @MockitoBean
    ListFileFetcher fetcher;

    @AfterEach
    void restoreTheSampleList() throws IOException {
        serveOfac(read("ofac-sdn-sample.xml"));
        refresh.refresh(ListSource.OFAC_SDN);
    }

    @Test
    void decisionMadeWithAnOlderListVersion_isReplayedWithThatVersion_andIsIdentical() throws Exception {
        String sample = new String(read("ofac-sdn-sample.xml"), StandardCharsets.UTF_8);
        // A tiny change, so the download is a new version even if another test already stored the sample.
        serveOfac((sample + "<!-- " + UUID.randomUUID() + " -->").getBytes(StandardCharsets.UTF_8));
        serveUn();
        refresh.refresh(ListSource.OFAC_SDN);
        refresh.refresh(ListSource.UN_CONSOLIDATED);
        ScreeningResult march = screen(LISTED);
        assertThat(march.outcome()).isEqualTo(ScreeningResult.Outcome.HOLD);
        String oldOfac = march.listVersions().stream()
                .filter(v -> v.startsWith("OFAC_SDN#"))
                .findFirst()
                .orElseThrow();

        // The next OFAC version no longer lists the person: the same name passes today.
        int first = sample.indexOf("<sdnEntry>");
        int end = sample.indexOf("</sdnEntry>", first) + "</sdnEntry>".length();
        serveOfac((sample.substring(0, first) + sample.substring(end)).getBytes(StandardCharsets.UTF_8));
        refresh.refresh(ListSource.OFAC_SDN);
        ScreeningResult today = screen(LISTED);
        assertThat(today.listVersions()).doesNotContain(oldOfac);
        assertThat(screening.evidenceFor(today.paymentId()))
                .noneMatch(e -> e.hit() && e.entryRef().equals("900001"));

        ReplayReport report = replays.replay(march.decisionId()).orElseThrow().report();
        assertThat(report.status()).isEqualTo(ReplayReport.Status.IDENTICAL);
        assertThat(report.listVersions()).contains(oldOfac);
        assertThat(report.replayed().orElseThrow().outcome()).isEqualTo("HOLD");
        assertThat(report.replayed().orElseThrow().evidence())
                .anySatisfy(e -> assertThat(e.listVersion()).isEqualTo(oldOfac));

        // Elasticsearch lost the old index (a restart without a disk): it is rebuilt for the replay.
        String index = "list-entries-ofac_sdn-v" + oldOfac.substring(oldOfac.indexOf('#') + 1);
        elasticsearch.indices().delete(d -> d.index(index.toLowerCase(Locale.ROOT)));
        var printed = new ByteArrayOutputStream();
        int exit = new ReplayCommand(replays, new PrintStream(printed, true, StandardCharsets.UTF_8))
                .execute(List.of(march.decisionId().toString()));

        String text = printed.toString(StandardCharsets.UTF_8);
        assertThat(exit).isEqualTo(ReplayCommand.IDENTICAL);
        assertThat(text).contains("Inputs", LISTED, "Versions", oldOfac, "Original: HOLD", "Replayed: HOLD");
        assertThat(text.strip()).endsWith("IDENTICAL");
        assertThat(elasticsearch.indices().exists(e -> e.index(index)).value()).isTrue();
    }

    @Test
    void unknownDecision_isEmpty() {
        assertThat(replays.replay(UUID.randomUUID())).isEmpty();
    }

    private ScreeningResult screen(String creditor) {
        UUID id = UUID.randomUUID();
        Instant at = Instant.now().truncatedTo(ChronoUnit.MICROS);
        jdbc.sql("insert into payment (id, idempotency_key, body_hash, end_to_end_id, debtor_name,"
                        + " debtor_account_masked, debtor_country, creditor_name, creditor_account_masked,"
                        + " creditor_country, amount, currency, channel, received_at)"
                        + " values (?, ?, ?, 'E2E-TC28', 'Karim Mansour', 'TN59 •••• 1234', 'TN', ?,"
                        + " 'FR76 •••• 5678', 'FR', 100, 'TND', 'TRANSFER', ?)")
                .params(id, "tc28-" + id, "0".repeat(64), creditor, Timestamp.from(at))
                .update();
        return screening.screen(new ScreeningRequest(
                id,
                PartyToScreen.named("Karim Mansour"),
                PartyToScreen.named(creditor),
                new ScreeningRequest.Activity("customer:" + id, new BigDecimal("100"), "TND", "FR", at)));
    }

    private void serveOfac(byte[] file) throws IOException {
        when(fetcher.fetch(ListSource.OFAC_SDN)).thenReturn(new FetchedFile(file, "https://example.test/SDN.XML"));
    }

    private void serveUn() throws IOException {
        when(fetcher.fetch(ListSource.UN_CONSOLIDATED))
                .thenReturn(new FetchedFile(read("un-consolidated-sample.xml"), "https://example.test/un.xml"));
    }

    private static byte[] read(String name) throws IOException {
        try (InputStream in = ReplayIT.class.getResourceAsStream("/lists/" + name)) {
            return in.readAllBytes();
        }
    }
}
