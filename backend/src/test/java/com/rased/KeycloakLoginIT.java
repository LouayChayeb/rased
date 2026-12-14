package com.rased;

import static org.assertj.core.api.Assertions.assertThat;

import dasniko.testcontainers.keycloak.KeycloakContainer;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.representations.idm.ClientRepresentation;
import org.keycloak.representations.idm.ProtocolMapperRepresentation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.json.JsonMapper;

/**
 * TC-37 (AC-US-26.1) with the real Keycloak and our realm file (infra/keycloak/rased-realm.json):
 * the app checks tokens that Keycloak issued, a payment channel gets in with client credentials,
 * and each test user's realm role decides what they may call.
 */
@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = "rased.test.fake-tokens=false") // use the real token checker
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
class KeycloakLoginIT {

    static final String CHANNEL_SECRET = "it-channel-secret";
    static final String PASSWORD = "it-demo-password";

    static final KeycloakContainer KEYCLOAK = new KeycloakContainer("quay.io/keycloak/keycloak:26.8.2")
            .withRealmImportFile("/keycloak/rased-realm.json")
            .withEnv("RASED_CHANNEL_SECRET", CHANNEL_SECRET)
            .withEnv("RASED_DEMO_PASSWORD", PASSWORD);

    static {
        KEYCLOAK.start();
    }

    @DynamicPropertySource
    static void issuer(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", KeycloakLoginIT::issuer);
    }

    static String issuer() {
        return KEYCLOAK.getAuthServerUrl() + "/realms/rased";
    }

    /**
     * People log in through the browser (authorization code + PKCE), which a test can't click
     * through. So the test adds a client that may exchange a username and password directly, with
     * the same audience as the real clients, only in this throwaway Keycloak.
     */
    @BeforeAll
    static void addPasswordClientForTests() {
        RealmResource realm = KEYCLOAK.getKeycloakAdminClient().realm("rased");
        var audience = new ProtocolMapperRepresentation();
        audience.setName("audience rased-api");
        audience.setProtocol("openid-connect");
        audience.setProtocolMapper("oidc-audience-mapper");
        audience.setConfig(Map.of("included.custom.audience", "rased-api", "access.token.claim", "true"));
        var client = new ClientRepresentation();
        client.setClientId("it-password");
        client.setPublicClient(true);
        client.setDirectAccessGrantsEnabled(true);
        client.setStandardFlowEnabled(false);
        client.setProtocolMappers(List.of(audience));
        realm.clients().create(client).close();
    }

    @LocalServerPort
    int port;

    @Autowired
    JsonMapper json;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void realmFile_hasThePublicPkceClientForTheUi() {
        ClientRepresentation ui = KEYCLOAK.getKeycloakAdminClient()
                .realm("rased")
                .clients()
                .findByClientId("rased-ui")
                .getFirst();

        assertThat(ui.isPublicClient()).isTrue();
        assertThat(ui.isDirectAccessGrantsEnabled()).isFalse();
        assertThat(ui.getAttributes()).containsEntry("pkce.code.challenge.method", "S256");
    }

    @Test
    void paymentChannel_withClientCredentials_canSendAPayment() throws Exception {
        String token = token(Map.of(
                "grant_type", "client_credentials", "client_id", "rased-channel", "client_secret", CHANNEL_SECRET));

        HttpResponse<String> response = http.send(
                HttpRequest.newBuilder(api("/api/v1/payments"))
                        .header("Authorization", "Bearer " + token)
                        .header("Content-Type", "application/json")
                        .header("Idempotency-Key", "kc-" + UUID.randomUUID())
                        .POST(HttpRequest.BodyPublishers.ofString("""
                                {"endToEndId":"KC-1","channel":"TRANSFER",
                                 "debtor":{"name":"Karim Mansour","account":"TN5904018104004942712345","country":"TN"},
                                 "creditor":{"name":"Youssef Gharbi","account":"TN5904018104004942799999","country":"TN"},
                                 "instructedAmount":{"amount":"120.000","currency":"TND"}}
                                """))
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"outcome\"");
    }

    @Test
    void wrongChannelSecret_getsNoToken() throws Exception {
        HttpResponse<String> response = tokenResponse(
                Map.of("grant_type", "client_credentials", "client_id", "rased-channel", "client_secret", "wrong"));

        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    void usersRealmRole_decidesWhatTheyMayCall() throws Exception {
        String admin = userToken("admin1");
        String analyst = userToken("analyst1");

        assertThat(get("/api/v1/lists/versions", admin).statusCode()).isEqualTo(200);
        assertThat(get("/api/v1/lists/versions", analyst).statusCode()).isEqualTo(403);
        assertThat(get("/api/v1/payments/" + UUID.randomUUID() + "/decision", analyst)
                        .statusCode())
                .isEqualTo(403);
    }

    @Test
    void wrongPassword_getsNoToken() throws Exception {
        HttpResponse<String> response = tokenResponse(Map.of(
                "grant_type", "password", "client_id", "it-password", "username", "analyst1", "password", "wrong"));

        // OAuth2 answers a wrong password with 400 invalid_grant (RFC 6749, section 5.2).
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).contains("invalid_grant").doesNotContain("access_token");
    }

    private String userToken(String username) throws IOException, InterruptedException {
        return token(Map.of(
                "grant_type", "password", "client_id", "it-password", "username", username, "password", PASSWORD));
    }

    private String token(Map<String, String> form) throws IOException, InterruptedException {
        HttpResponse<String> response = tokenResponse(form);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return json.readTree(response.body()).get("access_token").asString();
    }

    private HttpResponse<String> tokenResponse(Map<String, String> form) throws IOException, InterruptedException {
        String body = form.entrySet().stream()
                .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        return http.send(
                HttpRequest.newBuilder(URI.create(issuer() + "/protocol/openid-connect/token"))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path, String token) throws IOException, InterruptedException {
        return http.send(
                HttpRequest.newBuilder(api(path))
                        .header("Authorization", "Bearer " + token)
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private URI api(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
