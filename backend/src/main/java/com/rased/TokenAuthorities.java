package com.rased;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Turns a checked access token into the caller's permissions.
 *
 * <ul>
 *   <li>Roles become {@code ROLE_analyst}, {@code ROLE_supervisor}, {@code ROLE_admin}, {@code
 *       ROLE_channel}. Keycloak puts
 *       them in {@code realm_access.roles}; Microsoft Entra ID in {@code roles}. Both are read. Any
 *       other role in the token (Keycloak adds a few of its own) is ignored.
 *   <li>Scopes become {@code SCOPE_profile} and so on, read from {@code scope}.
 * </ul>
 *
 * The caller's name is {@code preferred_username} when the token has one (a person), otherwise
 * {@code azp} (the client id of a payment channel), otherwise {@code sub}.
 */
class TokenAuthorities implements Converter<Jwt, AbstractAuthenticationToken> {

    private static final Set<String> KNOWN_ROLES = Set.of(Roles.ANALYST, Roles.SUPERVISOR, Roles.ADMIN, Roles.CHANNEL);

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        return new JwtAuthenticationToken(jwt, authorities(jwt), name(jwt));
    }

    static Collection<GrantedAuthority> authorities(Jwt jwt) {
        var authorities = new ArrayList<GrantedAuthority>();
        for (String role : roles(jwt)) {
            if (KNOWN_ROLES.contains(role)) {
                authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
            }
        }
        String scope = jwt.getClaimAsString("scope");
        if (scope != null) {
            for (String s : scope.trim().split("\\s+")) {
                if (!s.isEmpty()) {
                    authorities.add(new SimpleGrantedAuthority("SCOPE_" + s));
                }
            }
        }
        return authorities;
    }

    private static List<String> roles(Jwt jwt) {
        var roles = new ArrayList<String>();
        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        if (realmAccess != null && realmAccess.get("roles") instanceof Collection<?> keycloak) {
            keycloak.forEach(r -> roles.add(String.valueOf(r)));
        }
        List<String> entra = jwt.getClaimAsStringList("roles");
        if (entra != null) {
            roles.addAll(entra);
        }
        return roles;
    }

    private static String name(Jwt jwt) {
        for (String claim : List.of("preferred_username", "azp", "sub")) {
            String value = jwt.getClaimAsString(claim);
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "unknown";
    }
}
