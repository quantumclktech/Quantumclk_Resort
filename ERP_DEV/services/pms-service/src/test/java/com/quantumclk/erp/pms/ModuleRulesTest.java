package com.quantumclk.erp.pms;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;

/** ADR-009 §3 rule 5: the module boundary rule, proven on fixtures, then applied to the real code. */
class ModuleRulesTest {

    @Test
    void aModuleReachingIntoAnotherModulesInternalsFails() {
        JavaClasses bad = new ClassFileImporter().importPackages("com.quantumclk.erp.pmsfixture.bad");
        assertThatThrownBy(() -> ModuleRules.check(bad, "com.quantumclk.erp.pmsfixture.bad"))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("rooms.internal");
    }

    @Test
    void usingAnotherModuleThroughItsApiPasses() {
        JavaClasses good = new ClassFileImporter().importPackages("com.quantumclk.erp.pmsfixture.good");
        assertThatCode(() -> ModuleRules.check(good, "com.quantumclk.erp.pmsfixture.good")).doesNotThrowAnyException();
    }

    @Test
    void pmsServiceKeepsItsModulesApart() {
        JavaClasses real = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.quantumclk.erp.pms");
        ModuleRules.check(real, "com.quantumclk.erp.pms");
    }
}
