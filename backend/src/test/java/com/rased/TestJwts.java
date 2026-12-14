package com.rased;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Access tokens for tests, shaped like Keycloak's, signed with a key made fresh for each test run
 * (never stored anywhere). The nested configuration replaces the real token checker in the
 * {@code test} profile, so every integration test checks tokens without a running Keycloak.
 * {@code KeycloakLoginIT} checks the real Keycloak realm.
 */
public final class TestJwts {

    public static final String ISSUER = "https://keycloak.test/realms/rased";
    public static final String AUDIENCE = "rased-api";

    private static final KeyPair KEYS = newKeyPair();
    private static final NimbusJwtEncoder ENCODER = encoder();

    private TestJwts() {}

    /** A person with these realm roles, as Keycloak would issue it. */
    public static String user(String username, String... roles) {
        return token(Map.of(
                "sub",
                "id-" + username,
                "preferred_username",
                username,
                "azp",
                "rased-ui",
                "realm_access",
                Map.of("roles", List.of(roles)),
                "scope",
                "openid profile"));
    }

    /** A payment channel's client-credentials token. */
    public static String channel() {
        return token(Map.of(
                "sub", "id-service-account-rased-channel",
                "azp", "rased-channel",
                "realm_access", Map.of("roles", List.of("channel", "default-roles-rased")),
                "scope", "profile email"));
    }

    /** Signed with the right key but meant for another API. */
    public static String forOtherAudience() {
        return encode(claims(
                Map.of("sub", "x", "realm_access", Map.of("roles", List.of("channel"))),
                "other-api",
                Instant.now().plusSeconds(300)));
    }

    /** Expired an hour ago. */
    public static String expired() {
        return encode(claims(
                Map.of("sub", "x", "realm_access", Map.of("roles", List.of("channel"))),
                AUDIENCE,
                Instant.now().minusSeconds(3600)));
    }

    private static String token(Map<String, Object> extra) {
        return encode(claims(extra, AUDIENCE, Instant.now().plusSeconds(300)));
    }

    private static JwtClaimsSet claims(Map<String, Object> extra, String audience, Instant expiresAt) {
        var builder = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .audience(List.of(audience))
                .issuedAt(expiresAt.minusSeconds(300))
                .expiresAt(expiresAt);
        extra.forEach(builder::claim);
        return builder.build();
    }

    private static String encode(JwtClaimsSet claims) {
        var header = JwsHeader.with(SignatureAlgorithm.RS256).keyId("test").build();
        return ENCODER.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    private static KeyPair newKeyPair() {
        try {
            var generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static NimbusJwtEncoder encoder() {
        RSAKey key = new RSAKey.Builder((RSAPublicKey) KEYS.getPublic())
                .privateKey((RSAPrivateKey) KEYS.getPrivate())
                .keyID("test")
                .build();
        JWKSource<SecurityContext> source = new ImmutableJWKSet<>(new JWKSet(key));
        return new NimbusJwtEncoder(source);
    }

    /** Checks tokens like production does (signature, expiry, issuer, audience), with the test key. */
    @Configuration(proxyBeanMethods = false)
    @Profile("test")
    @ConditionalOnProperty(name = "rased.test.fake-tokens", havingValue = "true", matchIfMissing = true)
    static class Decoder {

        @Bean
        JwtDecoder testJwtDecoder() {
            NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) KEYS.getPublic())
                    .build();
            decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                    new JwtTimestampValidator(),
                    new JwtIssuerValidator(ISSUER),
                    new JwtClaimValidator<List<String>>("aud", aud -> aud != null && aud.contains(AUDIENCE))));
            return decoder;
        }
    }
}
