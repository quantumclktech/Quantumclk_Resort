package com.quantumclk.erp.security;

import com.quantumclk.erp.security.PermissionCatalog.Status;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 2.2-R4 plan §3.1–§3.3, §4 (D-427…D-429): the permission catalogue file and the menu rules. */
class PermissionCatalogTest {

    /** The real role bundles in infra/auth0/tenant/tenant.yaml (2026-12-17). */
    static final List<String> ADMIN = List.of("audit.read", "employees.manage", "employees.read", "leads.assign", "leads.read_assigned",
            "leads.read_queue", "leads.read_team", "leads.reassign", "leads.report", "memberships.read_all", "memberships.read_own",
            "memberships.register", "memberships.report", "memberships.verify", "roles.assign",
            "grants.manage",   // grants.manage added in 2.2-R6b (D-453)
            "rooms.read", "rooms.configure", "housekeeping.tasks_complete", "housekeeping.inspect", "rooms.status_update", "rooms.status_override", "rooms.block");   // 2.3-M2 (D-465); status: 2.3-M3 (D-469)
    static final List<String> MANAGER = List.of("employees.read", "leads.assign", "leads.claim", "leads.read_assigned", "leads.read_queue",
            "leads.read_team", "leads.reassign", "memberships.read_all", "memberships.read_own", "memberships.register", "memberships.verify",
            "roles.request",   // roles.request added in 2.2-R6a (D-441)
            "rooms.read", "housekeeping.tasks_complete", "housekeeping.inspect", "rooms.status_update", "rooms.status_override", "rooms.block");   // 2.3-M2 (D-465); status: 2.3-M3 (D-469)
    static final List<String> SALES_EXECUTIVE = List.of("leads.claim", "leads.read_assigned", "leads.read_queue", "memberships.read_own",
            "memberships.register");
    /** Added in 2.2-R5 (D-431, D-432). */
    static final List<String> SALES_ADMIN = List.of("employees.manage_sales", "employees.read", "leads.assign", "leads.read_assigned",
            "leads.read_queue", "leads.read_team", "leads.reassign", "leads.report", "memberships.read_all", "memberships.read_own",
            "memberships.register", "memberships.report", "memberships.verify");
    static final List<String> MEMBERSHIP = List.of("memberships.read_all", "memberships.verify");

    final PermissionCatalog catalog = PermissionCatalog.load();

    @Test
    void theRealFileLoadsWithTodaysTwentyPermissions() {   // 17 + employees.manage_sales (2.2-R5) + roles.request (2.2-R6a) + grants.manage (2.2-R6b)
        assertThat(catalog.all()).hasSize(28);   // + rooms.read, rooms.configure (2.3-M2, D-465); + 4 status permissions (2.3-M3, D-469); + rooms.block (2.3-M4, D-476); + housekeeping.tasks_read_own (2.3-M5, D-481)
        assertThat(catalog.find("employees.manage")).get().satisfies(p -> {
            assertThat(p.status()).isEqualTo(Status.ENFORCED);
            assertThat(p.services()).containsExactly("access-service");
            assertThat(p.control()).isEqualTo(PermissionCatalog.Control.EDIT);
            assertThat(p.label()).isNotBlank();
        });
        assertThat(catalog.find("guests.provision")).get().satisfies(p -> assertThat(p.machineOnly()).isTrue());
        assertThat(catalog.find("nope.nothing")).isEmpty();
    }

    @Test
    void roomPermissionsBelongToPmsService() {   // 2.3-M2 plan §3.6, D-465
        assertThat(catalog.find("rooms.read")).get().satisfies(p -> {
            assertThat(p.module()).isEqualTo("rooms");
            assertThat(p.control()).isEqualTo(PermissionCatalog.Control.VIEW);
            assertThat(p.services()).containsExactly("pms-service");
            assertThat(p.sensitive()).isFalse();
        });
        assertThat(catalog.find("rooms.configure")).get().satisfies(p -> {
            assertThat(p.module()).isEqualTo("rooms");
            assertThat(p.control()).isEqualTo(PermissionCatalog.Control.CONFIGURE);
            assertThat(p.services()).containsExactly("pms-service");
            assertThat(p.sensitive()).isFalse();
        });
    }

    @Test
    void theUnbuiltLeadPermissionsAreReservedOrMenuOnly() {   // D-428
        assertThat(catalog.find("leads.read_team")).get().extracting(PermissionCatalog.Permission::status).isEqualTo(Status.MENU);
        for (String code : List.of("leads.read_queue", "leads.claim", "leads.read_assigned", "leads.assign", "leads.reassign")) {
            assertThat(catalog.find(code)).get().satisfies(p -> {
                assertThat(p.status()).as(code).isEqualTo(Status.RESERVED);
                assertThat(p.plannedIn()).as(code).isNotBlank();
            });
        }
    }

    @Test
    void roleEmployeeAndGrantManagementAreTheSensitivePermissions() {   // 2.2-R6a D-440; grants.manage 2.2-R6b D-453
        assertThat(catalog.all().stream().filter(PermissionCatalog.Permission::sensitive).map(PermissionCatalog.Permission::code))
                .containsExactlyInAnyOrder("employees.manage", "roles.assign", "grants.manage");
    }

    @Test
    void grantsManageIsEnforcedByAccessService() {   // 2.2-R6b, D-453: RESERVED in slice 1, endpoints from slice 2
        assertThat(catalog.find("grants.manage")).get().satisfies(p -> {
            assertThat(p.status()).isEqualTo(Status.ENFORCED);
            assertThat(p.services()).containsExactly("access-service");
            assertThat(p.module()).isEqualTo("grants");
            assertThat(p.control()).isEqualTo(PermissionCatalog.Control.CONFIGURE);
            assertThat(p.sensitive()).isTrue();
        });
    }

    @Test
    void roleRequestsAreEnforcedByAccessService() {   // 2.2-R6a, D-441: endpoints from slice 3
        assertThat(catalog.find("roles.request")).get().satisfies(p -> {
            assertThat(p.status()).isEqualTo(Status.ENFORCED);
            assertThat(p.services()).containsExactly("access-service");
            assertThat(p.module()).isEqualTo("roles");
            assertThat(p.sensitive()).isFalse();
        });
    }

    @Test
    void menusForTheRealBundlesAreTodays() {   // D-429, same as MeModulesTest in access-service
        assertThat(catalog.modulesFor(ADMIN)).containsExactly("employees", "memberships", "audit", "rooms", "housekeeping");   // rooms: 2.3-M2 (D-465); housekeeping: 2.3-M5
        assertThat(catalog.modulesFor(MANAGER)).containsExactly("dashboard", "employees", "leads", "memberships", "rooms", "housekeeping");
        assertThat(catalog.modulesFor(SALES_EXECUTIVE)).containsExactly("memberships");
        assertThat(catalog.modulesFor(SALES_ADMIN)).containsExactly("employees", "memberships");   // 2.2-R5 plan §3.1
        assertThat(catalog.modulesFor(MEMBERSHIP)).containsExactly("memberships");
        assertThat(catalog.modulesFor(List.of())).isEmpty();
        assertThat(catalog.modulesFor(List.of("leads.read_queue"))).isEmpty();   // a made-up set: no screen (plan §3.3)
    }

    @Test
    void forServiceListsWhatEachServiceEnforces() {
        assertThat(catalog.enforcedBy("lead-service")).containsExactly("leads.report");
        assertThat(catalog.enforcedBy("guest-service")).containsExactly("guests.provision");
        assertThat(catalog.enforcedBy("access-service")).contains("employees.manage", "memberships.verify", "roles.assign")
                .doesNotContain("leads.report", "leads.read_team");
    }

    private static PermissionCatalog parse(String json) {
        return PermissionCatalog.parse(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
    }

    private static String perm(String code, String extra) {
        return """
                {"code":"%s","module":"%s","control":"VIEW","label":"L","description":"D","sensitive":false,"services":["x-service"]%s}"""
                .formatted(code, code.substring(0, code.indexOf('.')), extra);
    }

    @Test
    void badFilesAreRefusedWithAClearMessage() {
        String ok = perm("a.read", ",\"status\":\"ENFORCED\"");
        assertThat(parse("{\"permissions\":[" + ok + "],\"modules\":[{\"key\":\"a\",\"label\":\"A\",\"anyOf\":[\"a.read\"]}]}").all()).hasSize(1);

        assertThatThrownBy(() -> parse("{\"permissions\":[" + ok + "," + ok + "],\"modules\":[]}")).hasMessageContaining("duplicate code a.read");
        assertThatThrownBy(() -> parse("{\"permissions\":[" + ok.replace("VIEW", "LOOK") + "],\"modules\":[]}")).hasMessageContaining("a.read");
        assertThatThrownBy(() -> parse("{\"permissions\":[" + perm("a.Bad", ",\"status\":\"ENFORCED\"") + "],\"modules\":[]}"))
                .hasMessageContaining("code a.Bad");
        assertThatThrownBy(() -> parse("{\"permissions\":[" + ok.replace("\"module\":\"a\"", "\"module\":\"b\"") + "],\"modules\":[]}"))
                .hasMessageContaining("module b");
        assertThatThrownBy(() -> parse("{\"permissions\":[" + perm("a.wait", ",\"status\":\"RESERVED\"") + "],\"modules\":[]}"))
                .hasMessageContaining("a.wait").hasMessageContaining("plannedIn");
        assertThatThrownBy(() -> parse("{\"permissions\":[" + perm("a.menu", ",\"status\":\"MENU\"") + "],\"modules\":[]}"))
                .hasMessageContaining("a.menu").hasMessageContaining("no module rule");
        assertThatThrownBy(() -> parse("{\"permissions\":[" + ok + "],\"modules\":[{\"key\":\"a\",\"label\":\"A\",\"anyOf\":[\"a.typo\"]}]}"))
                .hasMessageContaining("unknown permission a.typo");
        assertThatThrownBy(() -> parse("{\"permissions\":[" + ok + "],\"modules\":[{\"key\":\"a\",\"label\":\"A\",\"anyOf\":[]}]}"))
                .hasMessageContaining("module a").hasMessageContaining("anyOf");
    }
}
