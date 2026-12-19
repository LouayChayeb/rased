package com.rased.assistant;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;

/**
 * TC-23 / AC-US-22.1: the assistant has no tool or endpoint that changes a case or decision
 * (FR-AST-04, LLM06 excessive agency).
 */
@AnalyzeClasses(packages = "com.rased", importOptions = ImportOption.DoNotIncludeTests.class)
class AssistantBoundariesTest {

    @ArchTest
    static final ArchRule READS_CASES_ONLY_THROUGH_THE_READ_API = noClasses()
            .that()
            .resideInAPackage("com.rased.assistant..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(
                    "com.rased.cases.application..",
                    "com.rased.cases.domain..",
                    "com.rased.cases.port..",
                    "com.rased.cases.adapter..",
                    "com.rased.screening..",
                    "com.rased.intake..",
                    "com.rased.lists..")
            .because("the assistant may only read cases through CaseReadApi, which has no command method");

    @ArchTest
    static final ArchRule NO_CHANGING_ENDPOINTS = noMethods()
            .that()
            .areDeclaredInClassesThat()
            .resideInAPackage("com.rased.assistant..")
            .should()
            .beAnnotatedWith(PutMapping.class)
            .orShould()
            .beAnnotatedWith(PatchMapping.class)
            .orShould()
            .beAnnotatedWith(DeleteMapping.class)
            .because("the assistant answers; it never edits");

    @ArchTest
    static final ArchRule ONLY_EXPLAIN_AND_DRAFT = methods()
            .that()
            .areDeclaredInClassesThat()
            .resideInAPackage("com.rased.assistant..")
            .and()
            .areAnnotatedWith(PostMapping.class)
            .should()
            .haveNameMatching("explain|draftReport")
            .because("POST is used only to send a question; both endpoints return text and store nothing in cases");
}
