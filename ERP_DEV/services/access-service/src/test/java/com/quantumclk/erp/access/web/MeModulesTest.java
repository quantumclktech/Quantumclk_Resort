package com.quantumclk.erp.access.web;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The menu is decided from permissions only (D-420). With the real role bundles (infra/auth0/tenant/tenant.yaml,
 * 2026-12-15) every role gets exactly the menu it had when the menu read role names.
 */
class MeModulesTest {

    static final List<String> ADMIN = List.of("audit.read", "employees.manage", "employees.read", "leads.assign",
            "leads.read_assigned", "leads.read_queue", "leads.read_team", "leads.reassign", "leads.report",
            "memberships.read_all", "memberships.read_own", "memberships.register", "memberships.report",
            "memberships.verify", "roles.assign", "grants.manage", "rooms.read", "rooms.configure", "housekeeping.tasks_complete", "housekeeping.inspect", "rooms.status_update", "rooms.status_override", "rooms.block");   // grants.manage: 2.2-R6b (D-453); rooms.*: 2.3-M2 (D-465)
    static final List<String> MANAGER = List.of("employees.read", "leads.assign", "leads.claim", "leads.read_assigned",
            "leads.read_queue", "leads.read_team", "leads.reassign", "memberships.read_all", "memberships.read_own",
            "memberships.register", "memberships.verify", "roles.request", "rooms.read", "housekeeping.tasks_complete", "housekeeping.inspect", "rooms.status_update", "rooms.status_override", "rooms.block");   // roles.request: 2.2-R6a (D-441); rooms.read: 2.3-M2
    static final List<String> SALES_EXECUTIVE = List.of("leads.claim", "leads.read_assigned", "leads.read_queue",
            "memberships.read_own", "memberships.register");

    @Test
    void salesAdminOpensOnEmployeesWithoutDashboardOrLeads() {   // D-137
        assertThat(MeController.modules(List.of("ADMIN"), ADMIN)).containsExactly("employees", "memberships", "audit", "rooms", "housekeeping");
    }

    @Test
    void managerKeepsDashboardAndLeads() {
        assertThat(MeController.modules(List.of("MANAGER"), MANAGER)).containsExactly("dashboard", "employees", "leads", "memberships", "rooms", "housekeeping");
    }

    @Test
    void salesExecutiveSeesOnlyMemberships() {   // D-135
        assertThat(MeController.modules(List.of("SALES_EXECUTIVE"), SALES_EXECUTIVE)).containsExactly("memberships");
    }

    /** 2.2-R5 bundles (D-431, D-432). */
    static final List<String> SALES_ADMIN = List.of("employees.manage_sales", "employees.read", "leads.assign", "leads.read_assigned",
            "leads.read_queue", "leads.read_team", "leads.reassign", "leads.report", "memberships.read_all", "memberships.read_own",
            "memberships.register", "memberships.report", "memberships.verify");
    static final List<String> MEMBERSHIP = List.of("memberships.read_all", "memberships.verify");

    @Test
    void salesAdminGetsEmployeesWithSalesPerformanceAndMemberships() {   // 2.2-R5 plan §3.1
        assertThat(MeController.modules(List.of("SALES_ADMIN"), SALES_ADMIN)).containsExactly("employees", "memberships");
    }

    @Test
    void membershipDeskGetsMembershipsOnly() {
        assertThat(MeController.modules(List.of("MEMBERSHIP"), MEMBERSHIP)).containsExactly("memberships");
    }

    /** 2.3-M5 bundles (D-481). */
    static final List<String> HOUSEKEEPING_SUPERVISOR = List.of("rooms.read", "housekeeping.tasks_complete", "housekeeping.inspect");
    static final List<String> HOUSEKEEPER = List.of("housekeeping.tasks_read_own", "housekeeping.tasks_complete");

    @Test
    void housekeepingSupervisorGetsRoomsAndHousekeeping() {
        assertThat(MeController.modules(List.of("HOUSEKEEPING_SUPERVISOR"), HOUSEKEEPING_SUPERVISOR)).containsExactly("rooms", "housekeeping");
    }

    @Test
    void housekeeperGetsHousekeepingOnly()   /* 2.3-M5 plan §3.4 */ {
        assertThat(MeController.modules(List.of("HOUSEKEEPER"), HOUSEKEEPER)).containsExactly("housekeeping");
    }

    @Test
    void theRoleNameNoLongerChangesTheMenu() {
        assertThat(MeController.modules(List.of("ADMIN"), MANAGER)).isEqualTo(MeController.modules(List.of("MANAGER"), MANAGER));
    }
}
