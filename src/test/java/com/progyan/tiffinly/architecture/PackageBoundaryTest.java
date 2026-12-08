package com.progyan.tiffinly.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Enforces the package boundaries from {@code wiki/architecture.md}. Rules start empty
 * (only package documentation exists today) and keep holding as features land.
 */
@AnalyzeClasses(packages = "com.progyan.tiffinly", importOptions = ImportOption.DoNotIncludeTests.class)
class PackageBoundaryTest {

    @ArchTest
    static final ArchRule ui_is_not_depended_on_by_other_packages =
            noClasses()
                    .that().resideOutsideOfPackage("..tiffinly.ui..")
                    .and().resideOutsideOfPackage("..tiffinly..ui..")
                    // The entry point is the composition root: it builds the shell.
                    .and().doNotHaveSimpleName("TiffinlyApplication")
                    .should().dependOnClassesThat().resideInAPackage("..ui..")
                    .because("only the application entry point may depend on views or controllers");

    @ArchTest
    static final ArchRule domain_does_not_depend_on_ui_or_hardware_implementations =
            noClasses()
                    .that().resideInAnyPackage(
                            "..menu..", "..orders..", "..tokens..", "..payments..", "..cash..",
                            "..reports..", "..settings..", "..backup..", "..audit..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage("..ui..", "..hardware.printer..", "..hardware.audio..",
                            "..hardware.display..")
                    .because("hardware is downstream of commit and ui holds no business rules");

    @ArchTest
    static final ArchRule ui_does_not_use_repositories =
            noClasses()
                    .that().resideInAPackage("..ui..")
                    .should().dependOnClassesThat().haveSimpleNameEndingWith("Repository")
                    .because("views call application services, never persistence classes");
}
