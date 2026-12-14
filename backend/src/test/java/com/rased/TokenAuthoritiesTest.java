package com.rased;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

class TokenAuthoritiesTest {

    private static Jwt jwt(Map<String, Object> claims) {
        var builder = Jwt.withTokenValue("t")
                .header("alg", "RS256")
                .issuedAt(Instant.EPOCH)
                .expiresAt(Instant.EPOCH.plusSeconds(60));
        claims.forEach(builder::claim);
        return builder.build();
    }

    private static List<String> authorities(Map<String, Object> claims) {
        return new TokenAuthorities()
                .convert(jwt(claims)).getAuthorities().stream()
                        .map(GrantedAuthority::getAuthority)
                        .toList();
    }

    @Test
    void keycloakRealmRoles_becomeRoles_andKeycloakOwnRolesAreIgnored() {
        var claims = Map.<String, Object>of(
                "sub",
                "u1",
                "realm_access",
                Map.of("roles", List.of("analyst", "offline_access", "default-roles-rased")));

        assertThat(authorities(claims)).containsExactly("ROLE_analyst");
    }

    @Test
    void channelRole_isKept() {
        var claims = Map.<String, Object>of("sub", "c1", "realm_access", Map.of("roles", List.of("channel")));

        assertThat(authorities(claims)).containsExactly("ROLE_channel");
    }

    @Test
    void entraRoles_areReadToo() {
        assertThat(authorities(Map.of("sub", "u1", "roles", List.of("supervisor"))))
                .containsExactly("ROLE_supervisor");
    }

    @Test
    void scopes_becomeScopeAuthorities() {
        assertThat(authorities(Map.of("sub", "c1", "scope", "openid  profile")))
                .containsExactly("SCOPE_openid", "SCOPE_profile");
    }

    @Test
    void tokenWithoutRolesOrScopes_hasNoAuthorities() {
        assertThat(authorities(Map.of("sub", "u1"))).isEmpty();
    }

    @Test
    void name_isUsername_thenClientId_thenSubject() {
        var converter = new TokenAuthorities();

        assertThat(converter
                        .convert(jwt(Map.of("sub", "id-1", "preferred_username", "analyst1", "azp", "rased-ui")))
                        .getName())
                .isEqualTo("analyst1");
        assertThat(converter
                        .convert(jwt(Map.of("sub", "id-2", "azp", "rased-channel")))
                        .getName())
                .isEqualTo("rased-channel");
        assertThat(converter.convert(jwt(Map.of("sub", "id-3"))).getName()).isEqualTo("id-3");
    }
}
