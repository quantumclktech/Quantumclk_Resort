package com.quantumclk.erp.access.employee;

import com.quantumclk.erp.access.employee.RoleAssignmentPolicy.Decision;
import com.quantumclk.erp.access.employee.RoleAssignmentPolicy.Mode;
import com.quantumclk.erp.access.employee.RoleAssignmentPolicy.Rule;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** 2.2-R6a plan §3.2 (D-222, D-440, D-442, D-447): who may give or request which role, from the rule rows. */
class RoleAssignmentPolicyTest {

    /** The V10 seed. */
    static final List<Rule> SEED = List.of(
            new Rule("roles.assign", JobRole.ADMIN, Mode.GIVE), new Rule("roles.assign", JobRole.MANAGER, Mode.GIVE),
            new Rule("roles.assign", JobRole.SALES_ADMIN, Mode.GIVE), new Rule("roles.assign", JobRole.MEMBERSHIP, Mode.GIVE),
            new Rule("roles.assign", JobRole.SALES_EXECUTIVE, Mode.GIVE),
            new Rule("employees.manage", JobRole.SALES_EXECUTIVE, Mode.GIVE),
            new Rule("employees.manage_sales", JobRole.SALES_EXECUTIVE, Mode.GIVE),
            new Rule("roles.request", JobRole.SALES_ADMIN, Mode.REQUEST), new Rule("roles.request", JobRole.MEMBERSHIP, Mode.REQUEST),
            new Rule("roles.request", JobRole.SALES_EXECUTIVE, Mode.REQUEST));
    static final Set<String> SENSITIVE = Set.of("ADMIN");

    static final Set<String> ADMIN = Set.of("employees.read", "employees.manage", "roles.assign", "audit.read");
    static final Set<String> SALES_ADMIN = Set.of("employees.read", "employees.manage_sales");
    static final Set<String> MANAGER = Set.of("employees.read", "roles.request");

    static Decision decide(List<Rule> rules, Set<String> caller, JobRole target) {
        return RoleAssignmentPolicy.decide(rules, SENSITIVE, caller, target);
    }

    @Test
    void anAdminGivesEveryRoleAndTheSensitiveOneOnlyThroughFourEyes() {
        assertThat(decide(SEED, ADMIN, JobRole.ADMIN)).isEqualTo(Decision.FOUR_EYES);
        for (JobRole r : List.of(JobRole.MANAGER, JobRole.SALES_ADMIN, JobRole.MEMBERSHIP, JobRole.SALES_EXECUTIVE))
            assertThat(decide(SEED, ADMIN, r)).as(r.name()).isEqualTo(Decision.GIVE);
    }

    @Test
    void aSalesAdminGivesSalesExecutiveOnly() {   // D-138, D-433 kept
        assertThat(decide(SEED, SALES_ADMIN, JobRole.SALES_EXECUTIVE)).isEqualTo(Decision.GIVE);
        for (JobRole r : List.of(JobRole.ADMIN, JobRole.MANAGER, JobRole.SALES_ADMIN, JobRole.MEMBERSHIP))
            assertThat(decide(SEED, SALES_ADMIN, r)).as(r.name()).isEqualTo(Decision.DENIED);
    }

    @Test
    void employeeManagementWithoutRolesAssignGivesSalesExecutiveOnly() {   // R5 givingSalesAdminOrMembershipNeedsRolesAssign
        Set<String> noAssign = Set.of("employees.read", "employees.manage");
        assertThat(decide(SEED, noAssign, JobRole.SALES_EXECUTIVE)).isEqualTo(Decision.GIVE);
        assertThat(decide(SEED, noAssign, JobRole.SALES_ADMIN)).isEqualTo(Decision.DENIED);
    }

    @Test
    void aManagerRequestsButNeverTheSensitiveRoleOrManager() {   // D-441
        for (JobRole r : List.of(JobRole.SALES_ADMIN, JobRole.MEMBERSHIP, JobRole.SALES_EXECUTIVE))
            assertThat(decide(SEED, MANAGER, r)).as(r.name()).isEqualTo(Decision.REQUEST);
        assertThat(decide(SEED, MANAGER, JobRole.ADMIN)).isEqualTo(Decision.DENIED);
        assertThat(decide(SEED, MANAGER, JobRole.MANAGER)).isEqualTo(Decision.DENIED);
    }

    @Test
    void giveWinsOverRequestWhenTheCallerHoldsBoth() {
        Set<String> both = Set.of("roles.assign", "roles.request");
        assertThat(decide(SEED, both, JobRole.SALES_ADMIN)).isEqualTo(Decision.GIVE);
    }

    @Test
    void aSensitiveRoleIsNeverGivenOrRequestedWithoutRolesAssignEvenIfARowSaysSo() {   // plan §3.2 rule 1
        List<Rule> edited = List.of(new Rule("employees.manage_sales", JobRole.ADMIN, Mode.GIVE),
                new Rule("roles.request", JobRole.ADMIN, Mode.REQUEST));
        assertThat(decide(edited, SALES_ADMIN, JobRole.ADMIN)).isEqualTo(Decision.DENIED);
        assertThat(decide(edited, MANAGER, JobRole.ADMIN)).isEqualTo(Decision.DENIED);
    }

    @Test
    void noRowsOrNoPermissionsMeansDenied() {
        assertThat(decide(List.of(), ADMIN, JobRole.SALES_EXECUTIVE)).isEqualTo(Decision.DENIED);
        assertThat(decide(SEED, Set.of(), JobRole.SALES_EXECUTIVE)).isEqualTo(Decision.DENIED);
    }
}
