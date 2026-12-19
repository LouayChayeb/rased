package com.rased.assistant.domain;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * Who is asking, from the login token. Retrieval only searches what this person may see
 * (FR-AST-05, LLM08): the filter is part of the search itself, before any ranking.
 *
 * @param userId the token's subject
 * @param roles realm roles, e.g. {@code analyst}
 */
public record Viewer(String userId, Set<String> roles) {

    public Viewer {
        Objects.requireNonNull(userId, "userId");
        roles = Set.copyOf(roles);
    }

    /** Analysts read {@code ALL}; supervisors also {@code SUPERVISOR}; admins everything. */
    public Set<AccessScope> scopes() {
        var scopes = EnumSet.noneOf(AccessScope.class);
        boolean admin = roles.contains("admin");
        boolean supervisor = roles.contains("supervisor");
        if (admin || supervisor || roles.contains("analyst")) {
            scopes.add(AccessScope.ALL);
        }
        if (admin || supervisor) {
            scopes.add(AccessScope.SUPERVISOR);
        }
        if (admin) {
            scopes.add(AccessScope.ADMIN);
        }
        return scopes;
    }
}
