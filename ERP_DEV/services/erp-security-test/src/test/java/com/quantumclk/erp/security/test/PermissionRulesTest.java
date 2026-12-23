package com.quantumclk.erp.security.test;

import com.quantumclk.erp.security.PermissionCatalog;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The permission rules catch what they should and nothing else (2.2-R4 plan §3.4, D-231), on example classes. */
class PermissionRulesTest {

    /** x.read and x.write ENFORCED by x-service, y.wait RESERVED, y.menu MENU. */
    static final PermissionCatalog CATALOG = PermissionCatalog.parse(new ByteArrayInputStream("""
            {"permissions":[
              {"code":"x.read","module":"x","control":"VIEW","label":"L","description":"D","status":"ENFORCED","services":["x-service"]},
              {"code":"x.write","module":"x","control":"EDIT","label":"L","description":"D","status":"ENFORCED","services":["x-service"]},
              {"code":"y.wait","module":"y","control":"EDIT","label":"L","description":"D","status":"RESERVED","plannedIn":"later","services":["x-service"]},
              {"code":"y.menu","module":"y","control":"VIEW","label":"L","description":"D","status":"MENU","services":[]}],
             "modules":[{"key":"y","label":"Y","anyOf":["y.menu"]}]}""".getBytes(StandardCharsets.UTF_8)));

    static void match(Class<?>... classes) {
        PermissionRules.endpointsMatchCatalogue(new ClassFileImporter().importClasses(classes), "x-service", CATALOG);
    }

    // ---- 1. endpoints ↔ catalogue ----------------------------------------------------------------------------------

    @Test
    void goodControllersMatch() {
        assertThatCode(() -> match(Good.class, GoodClassLevel.class)).doesNotThrowAnyException();
    }

    @Test
    void aPermissionMissingFromTheCatalogueFailsTheBuild() {
        assertThatThrownBy(() -> match(Good.class, GoodClassLevel.class, Typo.class))
                .hasMessageContaining("PERM_x.raed (in [Typo]) is not in the permission catalogue");
    }

    @Test
    void anEnforcedPermissionWithoutEndpointFailsTheBuild() {
        assertThatThrownBy(() -> match(OnlyRead.class)).hasMessageContaining("x.write is ENFORCED for x-service").hasMessageContaining("no endpoint");
    }

    @Test
    void checkingAReservedOrMenuPermissionFailsUntilTheCatalogueSaysEnforced() {
        assertThatThrownBy(() -> match(Good.class, GoodClassLevel.class, UsesReserved.class))
                .hasMessageContaining("PERM_y.wait").hasMessageContaining("RESERVED").hasMessageContaining("make it ENFORCED");
    }

    @Test
    void permissionsNamedInCodeCountToo() {   // e.g. a filter chain's hasAuthority("PERM_x") or an authority check in a service
        assertThat(PermissionRules.namedPermissions(new ClassFileImporter().importClasses(InCode.class))).containsKey("x.write");
    }

    // ---- 2. generated checks ---------------------------------------------------------------------------------------

    @Test
    void generatedChecksPassForCorrectlyGuardedEndpoints() {
        try (var ctx = new AnnotationConfigApplicationContext(MethodSecurityOn.class, Good.class, GoodClassLevel.class)) {
            Map<String, DynamicTest> tests = PermissionRules.generatedChecks(ctx, CATALOG).collect(Collectors.toMap(DynamicTest::getDisplayName, Function.identity()));
            assertThat(tests.keySet()).contains("Good.read refuses a caller without x.read", "Good.read lets a caller with only x.read past the check",
                    "GoodClassLevel.write refuses a caller without x.write");
            assertThat(tests).hasSize(6);   // read, write (Good) + write (class level): 3 endpoints × 2; open() is skipped
            tests.values().forEach(t -> assertThatCode(() -> t.getExecutable().execute()).as(t.getDisplayName()).doesNotThrowAnyException());
        }
    }

    @Test
    void generatedChecksFailWhenThePermissionIsNotReallyChecked() {
        // Same annotations, but method security is off: nothing refuses the caller.
        try (var ctx = new AnnotationConfigApplicationContext(Good.class)) {
            List<DynamicTest> tests = PermissionRules.generatedChecks(ctx, CATALOG).toList();
            DynamicTest denied = tests.stream().filter(t -> t.getDisplayName().equals("Good.read refuses a caller without x.read")).findFirst().orElseThrow();
            assertThatThrownBy(() -> denied.getExecutable().execute()).hasMessageContaining("Good.read was not refused without x.read");
        }
    }

    @Test
    void anyOfTwoPermissionsGetsOneDeniedAndOneAllowedTestPerPermission() {   // 2.2-R5: employees.manage or manage_sales
        try (var ctx = new AnnotationConfigApplicationContext(MethodSecurityOn.class, AnyOf.class)) {
            Map<String, DynamicTest> tests = PermissionRules.generatedChecks(ctx, CATALOG).collect(Collectors.toMap(DynamicTest::getDisplayName, Function.identity()));
            assertThat(tests.keySet()).containsExactlyInAnyOrder("AnyOf.either refuses a caller without x.read or x.write",
                    "AnyOf.either lets a caller with only x.read past the check", "AnyOf.either lets a caller with only x.write past the check");
            tests.values().forEach(t -> assertThatCode(() -> t.getExecutable().execute()).as(t.getDisplayName()).doesNotThrowAnyException());
        }
        try (var ctx = new AnnotationConfigApplicationContext(AnyOf.class)) {   // method security off: the denied test fails
            DynamicTest denied = PermissionRules.generatedChecks(ctx, CATALOG)
                    .filter(t -> t.getDisplayName().startsWith("AnyOf.either refuses")).findFirst().orElseThrow();
            assertThatThrownBy(() -> denied.getExecutable().execute()).hasMessageContaining("was not refused");
        }
    }

    @Test
    void anUnsupportedExpressionIsReportedNotSkipped() {
        try (var ctx = new AnnotationConfigApplicationContext(MethodSecurityOn.class, Combined.class)) {
            List<DynamicTest> tests = PermissionRules.generatedChecks(ctx, CATALOG).toList();
            assertThat(tests).hasSize(1);
            assertThatThrownBy(() -> tests.getFirst().getExecutable().execute()).hasMessageContaining("is not hasAuthority('PERM_x') or hasAnyAuthority('PERM_x', …)");
        }
    }

    // ---- example classes -------------------------------------------------------------------------------------------

    @Configuration
    @EnableMethodSecurity
    static class MethodSecurityOn { }

    @RestController
    static class Good {
        @GetMapping("/x") @PreAuthorize("hasAuthority('PERM_x.read')") public String read(String q, int page) { return "ok"; }
        @PostMapping("/x") @PreAuthorize("hasAuthority('PERM_x.write')") public String write(String body) { return body.strip(); }   // NPE after the check: still "allowed"
        @GetMapping("/open") @PreAuthorize("isAuthenticated()") public String open() { return "ok"; }
    }

    @RestController
    @PreAuthorize("hasAuthority('PERM_x.write')")
    static class GoodClassLevel {
        @PostMapping("/w") public String write() { return "ok"; }
    }

    @RestController
    static class OnlyRead {
        @GetMapping("/o") @PreAuthorize("hasAuthority('PERM_x.read')") public String read() { return "ok"; }
    }

    @RestController
    static class Typo {
        @GetMapping("/t") @PreAuthorize("hasAuthority('PERM_x.raed')") public String read() { return "ok"; }
    }

    @RestController
    static class UsesReserved {
        @GetMapping("/r") @PreAuthorize("hasAuthority('PERM_y.wait')") public String read() { return "ok"; }
    }

    @RestController
    static class AnyOf {
        @PostMapping("/a") @PreAuthorize("hasAnyAuthority('PERM_x.read', 'PERM_x.write')") public String either() { return "ok"; }
    }

    @RestController
    static class Combined {
        @GetMapping("/c") @PreAuthorize("hasAuthority('PERM_x.read') and hasAuthority('PERM_x.write')") public String both() { return "ok"; }
    }

    static class InCode {
        static boolean canWrite(List<String> authorities) { return authorities.contains("PERM_x.write"); }
    }
}
