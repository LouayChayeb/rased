package com.rased;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Architecture rules from ADR-0002 (hexagonal domain) and CODING_STANDARDS.md.
 *
 * <p>The packages are still empty in week 0, so each rule allows "no matching classes". The rules
 * start biting as soon as code lands in a {@code domain} package.
 */
@AnalyzeClasses(packages = "com.rased", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule DOMAIN_IS_FREE_OF_FRAMEWORKS = noClasses()
            .that()
            .resideInAPackage("com.rased..domain..")
            .and()
            .doNotHaveSimpleName("package-info") // module annotations are allowed
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(
                    "org.springframework..", "jakarta.persistence..", "com.fasterxml.jackson..", "tools.jackson..")
            .because("business logic must run and be tested without Spring, JPA or JSON (ADR-0002)")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule DOMAIN_DOES_NOT_USE_ADAPTERS = noClasses()
            .that()
            .resideInAPackage("com.rased..domain..")
            .and()
            .doNotHaveSimpleName("package-info") // module annotations are allowed
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("com.rased..adapter..", "com.rased..application..")
            .because("dependencies point inwards: adapters use the domain, never the reverse")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule SHARED_HAS_NO_FRAMEWORKS = noClasses()
            .that()
            .resideInAPackage("com.rased.shared..")
            .and()
            .doNotHaveSimpleName("package-info") // module annotations are allowed
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("org.springframework..", "jakarta.persistence..")
            .because("shared value types are plain Java")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule NO_FLOATING_POINT_MONEY = noFields()
            .that()
            .haveNameMatching("(?i).*(amount|money|price|balance|fee).*")
            .should()
            .haveRawType(double.class)
            .orShould()
            .haveRawType(float.class)
            .orShould()
            .haveRawType(Double.class)
            .orShould()
            .haveRawType(Float.class)
            .because("money is BigDecimal, never double or float (scores and probabilities may be double)")
            .allowEmptyShould(true);
}
