package com.quantumclk.erp.security;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 2.2-R6a slice 2 (D-446): the role → permission bundles shipped beside the catalogue, and which roles are sensitive. */
class RoleBundlesTest {

    final PermissionCatalog catalog = PermissionCatalog.load();
    final RoleBundles bundles = RoleBundles.load();

    @Test
    void theRealFileHasTodaysSevenRolesWithTheTenantBundles() {   // same lists as PermissionCatalogTest (tenant.yaml)
        assertThat(bundles.roles()).containsExactly("ADMIN", "MANAGER", "SALES_ADMIN", "MEMBERSHIP", "SALES_EXECUTIVE",
                "HOUSEKEEPING_SUPERVISOR", "HOUSEKEEPER");   // housekeeping: 2.3-M5, D-481
        assertThat(bundles.permissionsOf("HOUSEKEEPING_SUPERVISOR")).containsExactlyInAnyOrder("rooms.read", "housekeeping.tasks_complete",
                "housekeeping.inspect");
        assertThat(bundles.permissionsOf("HOUSEKEEPER")).containsExactlyInAnyOrder("housekeeping.tasks_read_own", "housekeeping.tasks_complete");
        assertThat(bundles.permissionsOf("ADMIN")).containsExactlyInAnyOrderElementsOf(PermissionCatalogTest.ADMIN);
        assertThat(bundles.permissionsOf("MANAGER")).containsExactlyInAnyOrderElementsOf(PermissionCatalogTest.MANAGER);
        assertThat(bundles.permissionsOf("SALES_ADMIN")).containsExactlyInAnyOrderElementsOf(PermissionCatalogTest.SALES_ADMIN);
        assertThat(bundles.permissionsOf("MEMBERSHIP")).containsExactlyInAnyOrderElementsOf(PermissionCatalogTest.MEMBERSHIP);
        assertThat(bundles.permissionsOf("SALES_EXECUTIVE")).containsExactlyInAnyOrderElementsOf(PermissionCatalogTest.SALES_EXECUTIVE);
        assertThat(bundles.permissionsOf("RECEPTION")).isEmpty();   // not created yet (ADR-007 §4 rule 7)
    }

    @Test
    void adminIsTheOnlySensitiveRole() {   // D-440: a role holding any sensitive permission
        assertThat(bundles.sensitiveRoles(catalog)).containsExactly("ADMIN");
        assertThat(bundles.isSensitive("ADMIN", catalog)).isTrue();
        assertThat(bundles.isSensitive("MANAGER", catalog)).isFalse();
        assertThat(bundles.isSensitive("NOPE", catalog)).isFalse();
    }

    @Test
    void holdersListsTheRolesThatBundleAPermission() {   // for the Permissions screen (plan §3.5)
        assertThat(bundles.holders("roles.request")).containsExactly("MANAGER");
        assertThat(bundles.holders("grants.manage")).containsExactly("ADMIN");   // 2.2-R6b, D-453
        assertThat(bundles.holders("memberships.verify")).containsExactly("ADMIN", "MANAGER", "SALES_ADMIN", "MEMBERSHIP");
        assertThat(bundles.holders("guests.provision")).isEmpty();   // machine-only
    }

    @Test
    void bundlesUseOnlyCatalogueCodesAndNoMachineOnlyOnes() {
        assertThat(bundles.problems(catalog)).isEmpty();
        RoleBundles bad = parse("{\"roles\":[{\"name\":\"X\",\"permissions\":[\"a.typo\",\"guests.provision\"]}]}");
        assertThat(bad.problems(catalog)).containsExactly("role X holds a.typo, which is not in the catalogue",
                "role X holds guests.provision, which is machine-only");
    }

    @Test
    void badFilesAreRefusedWithAClearMessage() {
        assertThat(parse("{\"roles\":[{\"name\":\"X\",\"permissions\":[\"a.read\"]}]}").permissionsOf("X")).isEqualTo(Set.of("a.read"));
        assertThatThrownBy(() -> parse("{\"roles\":[{\"name\":\"X\",\"permissions\":[]},{\"name\":\"X\",\"permissions\":[]}]}"))
                .hasMessageContaining("duplicate role X");
        assertThatThrownBy(() -> parse("{\"roles\":[{\"name\":\"bad name\",\"permissions\":[]}]}")).hasMessageContaining("bad name");
        assertThatThrownBy(() -> parse("{\"roles\":[{\"name\":\"X\",\"permissions\":[\"a.read\",\"a.read\"]}]}"))
                .hasMessageContaining("X").hasMessageContaining("a.read twice");
        assertThatThrownBy(() -> parse("not json")).hasMessageContaining("Role bundles");
    }

    private static RoleBundles parse(String json) {
        return RoleBundles.parse(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
    }
}
