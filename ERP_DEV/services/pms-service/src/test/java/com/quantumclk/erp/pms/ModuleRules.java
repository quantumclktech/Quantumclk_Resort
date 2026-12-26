package com.quantumclk.erp.pms;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import java.util.List;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.lang.ArchRule;

/**
 * ADR-009 §3: a pms module uses another only through that module's root package (its {@code *Api} interfaces and
 * value types). Everything else of a module lives in its {@code internal} sub-package, and entities and repositories
 * always do. Written before the first module code (2.3-M2 plan §3.7).
 */
final class ModuleRules {
    static final List<String> MODULES = List.of("rooms", "reservations", "frontoffice", "housekeeping");

    private ModuleRules() {}

    static void check(JavaClasses classes, String basePackage) {
        for (String module : MODULES) {
            noInternalAccess(basePackage, module).check(classes);
        }
        persistenceStaysInternal(basePackage).check(classes);
    }

    static ArchRule noInternalAccess(String basePackage, String module) {
        String own = basePackage + "." + module + "..";
        return noClasses().that().resideOutsideOfPackage(own)
                .should().dependOnClassesThat().resideInAPackage(basePackage + "." + module + ".internal..")
                .as("Only the " + module + " module itself may use " + module + ".internal (ADR-009 §3)")
                .allowEmptyShould(true);
    }

    static ArchRule persistenceStaysInternal(String basePackage) {
        return classes().that().resideInAPackage(basePackage + "..")
                .and().areAnnotatedWith("jakarta.persistence.Entity")
                .or().areAssignableTo("org.springframework.data.repository.Repository")
                .should().resideInAPackage("..internal..")
                .as("Entities and repositories live in a module's internal package (ADR-009 §3)")
                .allowEmptyShould(true);
    }
}
