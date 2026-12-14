package com.rased.lists.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import com.rased.PostgresTestcontainer;
import com.rased.TestJwts;
import com.rased.lists.domain.Checksum;
import com.rased.lists.domain.EntityType;
import com.rased.lists.domain.ListEntry;
import com.rased.lists.domain.ListSource;
import com.rased.lists.domain.ListVersion;
import com.rased.lists.port.ListVersionStore;
import com.rased.shared.ListVersionId;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** TC-04 (AC-US-04.1): the list-versions endpoint shows counts and changes between versions. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
class ListVersionsEndpointIT {

    @LocalServerPort
    int port;

    @Autowired
    ListVersionStore store;

    @Test
    void versions_showChecksumCountsAndAddedRemoved() throws IOException, InterruptedException {
        ListVersion v1 = version(1, "1", 3);
        ListVersion v2 = version(2, "2", 4);
        store.save(v1, new byte[] {1}, List.of(entry("A"), entry("B"), entry("C")));
        store.save(v2, new byte[] {2}, List.of(entry("A"), entry("B"), entry("D"), entry("E")));
        store.makeCurrent(v2);

        HttpResponse<String> response = HttpClient.newHttpClient()
                .send(
                        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/lists/versions"))
                                .header("Authorization", "Bearer " + TestJwts.user("admin1", "admin"))
                                .build(),
                        HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        String body = response.body().replace(" ", "");
        assertThat(body)
                .contains("\"versionId\":\"UN_CONSOLIDATED#2\"")
                .contains("\"entryCount\":4,\"added\":2,\"removed\":1,\"current\":true")
                .contains("\"entryCount\":3,\"added\":3,\"removed\":0,\"current\":false")
                .contains("\"checksumSha256\":\"" + "2".repeat(64) + "\"")
                .contains("\"downloadedAt\":\"2026-12-14T03:00:02Z\"");
    }

    private static ListVersion version(long sequence, String checksumChar, int entryCount) {
        return new ListVersion(
                UUID.randomUUID(),
                new ListVersionId(ListSource.UN_CONSOLIDATED.name(), sequence),
                new Checksum(checksumChar.repeat(64)),
                "https://example.test/consolidated.xml",
                Instant.parse("2026-12-14T03:00:00Z").plusSeconds(sequence),
                entryCount);
    }

    private static ListEntry entry(String ref) {
        return new ListEntry(
                ref, EntityType.ENTITY, "Entity " + ref, List.of(), Optional.empty(), Optional.empty(), List.of());
    }
}
