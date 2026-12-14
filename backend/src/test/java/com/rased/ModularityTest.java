package com.rased;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

/**
 * Checks the module structure without starting Spring.
 *
 * <p>{@code verify()} fails the build if a module reaches into another module's internals, or if
 * two modules depend on each other in a cycle.
 */
class ModularityTest {

    private final ApplicationModules modules = ApplicationModules.of(RasedApplication.class);

    @Test
    void modules_respectBoundaries() {
        modules.verify();
    }

    @Test
    void modules_areTheSevenPlannedOnesPlusShared() {
        var names = modules.stream().map(ApplicationModule::getIdentifier).map(Object::toString);

        assertThat(names.collect(Collectors.toSet()))
                .containsExactlyInAnyOrder(
                        "intake", "lists", "screening", "monitoring", "cases", "assistant", "audit", "shared");
    }

    @Test
    void writeModuleDocumentation() {
        // Writes PlantUML/C4 diagrams of the modules to target/spring-modulith-docs.
        new Documenter(modules).writeDocumentation();
    }
}
