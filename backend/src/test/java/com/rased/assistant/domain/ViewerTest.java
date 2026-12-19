package com.rased.assistant.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;

class ViewerTest {

    @Test
    void eachRoleSeesItsScopes() {
        assertThat(new Viewer("a", Set.of("analyst")).scopes()).containsExactly(AccessScope.ALL);
        assertThat(new Viewer("s", Set.of("supervisor")).scopes())
                .containsExactly(AccessScope.ALL, AccessScope.SUPERVISOR);
        assertThat(new Viewer("x", Set.of("admin")).scopes()).containsExactly(AccessScope.values());
    }

    @Test
    void noAnalystRoleSeesNothing() {
        assertThat(new Viewer("c", Set.of("channel")).scopes()).isEmpty();
        assertThat(new Viewer("n", Set.of()).scopes()).isEmpty();
    }
}
