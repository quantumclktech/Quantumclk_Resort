package com.quantumclk.erp.access;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 2.2-R6a slice 4 (plan §3.5, D-446): the Permissions screen's data — catalogue rows with the roles that hold each. */
class PermissionsEndpointTest extends IdentityStack {

    @Test
    void anAdminSeesEveryStaffPermissionWithItsHolders() throws Exception {
        mvc.perform(get("/api/v1/admin/permissions").header("Authorization", ADMIN_TOKEN)).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(27)))   // 28 in the catalogue (rooms.read, rooms.configure: 2.3-M2; 4 status permissions: 2.3-M3; rooms.block: 2.3-M4; housekeeping.tasks_read_own: 2.3-M5) minus the machine-only guests.provision
                .andExpect(jsonPath("$[?(@.code == 'guests.provision')]").isEmpty())
                .andExpect(jsonPath("$[?(@.code == 'roles.assign')].sensitive").value(true))
                .andExpect(jsonPath("$[?(@.code == 'roles.assign')].holders[*]", contains("ADMIN")))
                .andExpect(jsonPath("$[?(@.code == 'roles.request')].holders[*]", contains("MANAGER")))
                .andExpect(jsonPath("$[?(@.code == 'grants.manage')].sensitive").value(true))   // 2.2-R6b, D-453
                .andExpect(jsonPath("$[?(@.code == 'grants.manage')].holders[*]", contains("ADMIN")))
                .andExpect(jsonPath("$[?(@.code == 'memberships.verify')].holders[*]", contains("ADMIN", "MANAGER", "SALES_ADMIN", "MEMBERSHIP")))
                .andExpect(jsonPath("$[?(@.code == 'employees.read')].label").value("View employees"))
                .andExpect(jsonPath("$[?(@.code == 'leads.claim')].status").value("RESERVED"));
    }

    @Test
    void onlyRolesAssignHoldersSeeIt() throws Exception {
        mvc.perform(get("/api/v1/admin/permissions").header("Authorization", token(List.of("SALES_ADMIN"), List.of("employees.read", "employees.manage_sales"))))
                .andExpect(status().isForbidden());
    }
}
