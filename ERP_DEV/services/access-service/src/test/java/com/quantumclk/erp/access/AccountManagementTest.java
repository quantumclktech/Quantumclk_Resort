package com.quantumclk.erp.access;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** REQ-IAM-010 and account management against the fake identity provider (FakeIdentity; Auth0 calls are covered by Auth0AdminTest). */
class AccountManagementTest extends IdentityStack {

    private String createSales(String username) throws Exception {
        String body = """
                {"firstName":"Sam","lastName":"Lee","email":"%s@example.test","username":"%s","mobile":"+9198%08d","jobRole":"SALES_EXECUTIVE","pan":"%s"}"""
                .formatted(username, username, Math.abs(username.hashCode()) % 100000000, TestSupport.pan(username));
        String r = mvc.perform(post("/api/v1/admin/employees").header("Authorization", ADMIN_TOKEN)
                        .header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json").content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(r).get("id").asString();
    }

    @Test
    void deactivateBlocksInTheIdentityProviderEndsSessionsAndReactivateRestores() throws Exception {
        String id = createSales("deact.user");
        mvc.perform(patch("/api/v1/admin/employees/" + id + "/status").header("Authorization", ADMIN_TOKEN)
                .contentType("application/json").content("{\"active\":false}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("A reason is required."));

        mvc.perform(patch("/api/v1/admin/employees/" + id + "/status").header("Authorization", ADMIN_TOKEN)
                .contentType("application/json").content("{\"active\":false,\"reason\":\"Left the company\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DISABLED"))
                .andExpect(jsonPath("$.statusReason").value("Left the company"));
        String sub = idpSubject(id);
        assertThat(IDP.users.get(sub).enabled()).isFalse();
        assertThat(IDP.loggedOut).contains(sub);
        // Instant sign-out at the gateway: the blocklist key with the 6-minute TTL (D-370)
        org.mockito.Mockito.verify(TestSupport.REDIS).set(org.mockito.ArgumentMatchers.eq("erp:blocklist:" + sub),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.eq(java.time.Duration.ofMinutes(6)));

        // The sync job must not flip it back: the identity provider says blocked too.
        jobs.sync();
        mvc.perform(get("/api/v1/admin/employees/" + id).header("Authorization", ADMIN_TOKEN)).andExpect(jsonPath("$.status").value("DISABLED"));

        mvc.perform(patch("/api/v1/admin/employees/" + id + "/status").header("Authorization", ADMIN_TOKEN)
                .contentType("application/json").content("{\"active\":true,\"reason\":\"Rejoined\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("INVITED")); // setup still pending
        assertThat(IDP.users.get(sub).enabled()).isTrue();
    }

    @Test
    void riskyActionsNeedAnOtpFromTheLastFiveMinutes() throws Exception {   // D-191
        String id = createSales("stepup.user");
        long tenMinutesAgo = java.time.Instant.now().minusSeconds(600).getEpochSecond();
        String stale = "Bearer " + TestSupport.sign(TestSupport.claims(ADMIN, List.of("ADMIN"),
                List.of("employees.read", "employees.manage", "roles.assign")).claim(com.quantumclk.erp.access.security.StepUp.MFA_TIME_CLAIM, tenMinutesAgo).build());
        String noOtp = "Bearer " + TestSupport.sign(TestSupport.claims(ADMIN, List.of("ADMIN"),
                List.of("employees.read", "employees.manage", "roles.assign")).claim(com.quantumclk.erp.access.security.StepUp.MFA_TIME_CLAIM, null).build());
        for (String t : List.of(stale, noOtp)) {
            mvc.perform(patch("/api/v1/admin/employees/" + id + "/status").header("Authorization", t)
                    .contentType("application/json").content("{\"active\":false,\"reason\":\"x\"}"))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));
            mvc.perform(put("/api/v1/admin/employees/" + id + "/role").header("Authorization", t)
                    .contentType("application/json").content("{\"role\":\"SALES_EXECUTIVE\",\"reason\":\"x\"}"))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));
        }
        assertThat(IDP.users.get(idpSubject(id)).enabled()).isTrue();   // nothing changed
    }

    @Test
    void roleChangeNeedsRolesAssignAndFollowsTheTable() throws Exception {   // D-138, R6a D-442
        String id = createSales("role.user");
        String manager = token(List.of("MANAGER"), List.of("employees.read"));
        mvc.perform(put("/api/v1/admin/employees/" + id + "/role").header("Authorization", manager)
                .contentType("application/json").content("{\"role\":\"SALES_EXECUTIVE\",\"reason\":\"x\"}")).andExpect(status().isForbidden());

        // ADMIN is sensitive: four-eyes only (D-440); MANAGER may be given but not with Sales as main department (D-425).
        mvc.perform(put("/api/v1/admin/employees/" + id + "/role").header("Authorization", ADMIN_TOKEN)
                .contentType("application/json").content("{\"role\":\"ADMIN\",\"reason\":\"Promotion\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("APPROVAL_REQUIRED"));
        mvc.perform(put("/api/v1/admin/employees/" + id + "/role").header("Authorization", ADMIN_TOKEN)
                .contentType("application/json").content("{\"role\":\"MANAGER\",\"reason\":\"Promotion\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ROLE_NOT_ALLOWED_IN_DEPARTMENT"));
        mvc.perform(put("/api/v1/admin/employees/" + id + "/role").header("Authorization", ADMIN_TOKEN)
                .contentType("application/json").content("{\"role\":\"SALES_EXECUTIVE\",\"reason\":\"No change\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.jobRole").value("SALES_EXECUTIVE"));
        assertThat(IDP.roles.get(idpSubject(id))).contains("SALES_EXECUTIVE").doesNotContain("MANAGER", "ADMIN");
    }

    @Test
    void createFollowsTheAssignableRolesTable() throws Exception {   // D-138, R6a D-442: MANAGER given directly, ADMIN only by four-eyes
        String admin = """
                {"firstName":"Max","lastName":"Roy","email":"max.admin@example.test","username":"max.admin","mobile":"+919811111111","jobRole":"ADMIN","pan":"ABCPM1111M"}""";
        mvc.perform(post("/api/v1/admin/employees").header("Authorization", ADMIN_TOKEN)
                        .header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json").content(admin))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("APPROVAL_REQUIRED"));
        String manager = admin.replace("max.admin", "max.manager").replace("\"ADMIN\"", "\"MANAGER\"");
        mvc.perform(post("/api/v1/admin/employees").header("Authorization", ADMIN_TOKEN)
                        .header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json").content(manager))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.jobRole").value("MANAGER"));
        String noRole = """
                {"firstName":"Nia","lastName":"Das","email":"nia.das@example.test","username":"nia.das","mobile":"+919822222222","pan":"abcpn 2222 n"}""";
        mvc.perform(post("/api/v1/admin/employees").header("Authorization", ADMIN_TOKEN)
                        .header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json").content(noRole))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.jobRole").value("SALES_EXECUTIVE"))
                .andExpect(jsonPath("$.panMasked").value("XXXXXX222N"));   // normalised, then masked
        // Only the mask and a keyed hash are stored, never the PAN itself.
        assertThat(jdbc.queryForObject("SELECT pan_masked || pan_hash FROM employee WHERE username = 'nia.das'", String.class))
                .startsWith("XXXXXX222N").doesNotContain("ABCPN");
    }

    @Test
    void panIsRequiredValidatedAndUnique() throws Exception {   // D-139
        String base = """
                {"firstName":"Pan","lastName":"Test","email":"%s@example.test","username":"%s","mobile":"%s"%s}""";
        String[][] bad = {{"pan.none", "+919833333331", ""}, {"pan.short", "+919833333332", ",\"pan\":\"ABCP1234F\""},
                {"pan.company", "+919833333333", ",\"pan\":\"ABCCE1234F\""}};
        for (String[] b : bad) {
            mvc.perform(post("/api/v1/admin/employees").header("Authorization", ADMIN_TOKEN)
                            .header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json")
                            .content(base.formatted(b[0], b[0], b[1], b[2])))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.pan").exists());
        }
        mvc.perform(post("/api/v1/admin/employees").header("Authorization", ADMIN_TOKEN)
                        .header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json")
                        .content(base.formatted("pan.one", "pan.one", "+919833333334", ",\"pan\":\"ABCPQ4444Q\"")))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/admin/employees").header("Authorization", ADMIN_TOKEN)
                        .header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json")
                        .content(base.formatted("pan.two", "pan.two", "+919833333335", ",\"pan\":\"abcpq4444q\"")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("An employee with this PAN already exists."));
    }

    @Test
    void resendInviteSendsAnotherEmailAndIsLimitedTo3PerHour() throws Exception {
        String id = createSales("resend.user");
        for (int i = 0; i < 3; i++) {
            mvc.perform(post("/api/v1/admin/employees/" + id + "/resend-invite").header("Authorization", ADMIN_TOKEN))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("INVITED"));
        }
        mvc.perform(post("/api/v1/admin/employees/" + id + "/resend-invite").header("Authorization", ADMIN_TOKEN))
                .andExpect(status().isTooManyRequests());
        assertThat(MAIL.to("resend.user@example.test")).hasSize(4); // first invite + 3 resends
    }

    @Test
    void inviteStatusFollowsTheLinkAndExpiresAfter72Hours() throws Exception {   // D-393, 2.0 §2A
        String used = createSales("link.used");
        assertThat(jdbc.queryForObject("SELECT invite_sent_at FROM employee WHERE id = ?::uuid", java.time.Instant.class, used)).isNotNull();
        IDP.setPassword(idpSubject(used));
        jobs.sync();
        mvc.perform(get("/api/v1/admin/employees/" + used).header("Authorization", ADMIN_TOKEN)).andExpect(jsonPath("$.status").value("PASSWORD_SET"));
        IDP.signIn(idpSubject(used));
        jobs.sync();
        mvc.perform(get("/api/v1/admin/employees/" + used).header("Authorization", ADMIN_TOKEN)).andExpect(jsonPath("$.status").value("ACTIVE"));

        String unused = createSales("link.unused");
        jdbc.update("UPDATE employee SET invite_sent_at = now() - interval '73 hours' WHERE id = ?::uuid", unused);
        jobs.sync();
        mvc.perform(get("/api/v1/admin/employees/" + unused).header("Authorization", ADMIN_TOKEN)).andExpect(jsonPath("$.status").value("INVITE_EXPIRED"));

        mvc.perform(post("/api/v1/admin/employees/" + unused + "/resend-invite").header("Authorization", ADMIN_TOKEN))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("INVITED"));
        jobs.sync();   // the new link is fresh, so it stays INVITED
        mvc.perform(get("/api/v1/admin/employees/" + unused).header("Authorization", ADMIN_TOKEN)).andExpect(jsonPath("$.status").value("INVITED"));
        assertThat(MAIL.to("link.unused@example.test")).hasSize(2);

        // Resend is only for people who haven't set a password yet.
        mvc.perform(post("/api/v1/admin/employees/" + used + "/resend-invite").header("Authorization", ADMIN_TOKEN))
                .andExpect(status().isConflict());
    }

    private String read(String id) throws Exception {
        return mvc.perform(get("/api/v1/admin/employees/" + id).header("Authorization", ADMIN_TOKEN)).andReturn().getResponse().getContentAsString();
    }

    private org.springframework.test.web.servlet.ResultActions edit(String id, String token, String body) throws Exception {
        return mvc.perform(patch("/api/v1/admin/employees/" + id).header("Authorization", token).contentType("application/json").content(body));
    }

    @Test
    void adminEditsNameMobileWhatsappAndPanAndTheNameReachesAuth0() throws Exception {   // D-391
        String id = createSales("edit.user");
        int version = JSON.readTree(read(id)).get("version").asInt();
        String newPan = TestSupport.pan("edit.user.new");
        edit(id, ADMIN_TOKEN, """
                {"version":%d,"firstName":" Samir ","lastName":"Rao","mobile":"+91 90000 11122","whatsappOptIn":true,"pan":"%s"}"""
                .formatted(version, newPan.toLowerCase()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Samir")).andExpect(jsonPath("$.lastName").value("Rao"))
                .andExpect(jsonPath("$.mobile").value("+919000011122")).andExpect(jsonPath("$.whatsappOptIn").value(true))
                .andExpect(jsonPath("$.panMasked").value(org.hamcrest.Matchers.endsWith(newPan.substring(6))))
                .andExpect(jsonPath("$.email").value("edit.user@example.test")).andExpect(jsonPath("$.version").value(version + 1));
        assertThat(IDP.names.get(idpSubject(id))).isEqualTo("Samir Rao");

        var audit = jdbc.queryForMap("SELECT before_json::text AS b, after_json::text AS a, actor_label FROM audit_event "
                + "WHERE entity_id = ?::uuid AND action = 'EMPLOYEE_UPDATED'", id);
        assertThat((String) audit.get("a")).contains("Samir", "+919000011122").doesNotContain(newPan);
        assertThat((String) audit.get("b")).contains("Sam", "Lee").doesNotContain(TestSupport.pan("edit.user"));

        // Email and username are not editable: unknown to the request, so nothing changes.
        edit(id, ADMIN_TOKEN, "{\"version\":%d,\"whatsappOptIn\":true,\"email\":\"other@example.test\",\"username\":\"other\"}".formatted(version + 1))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(version + 1));   // no change, no new version
    }

    @Test
    void editIsRefusedForStaleVersionsDuplicatesBadInputAndNonAdmins() throws Exception {
        String a = createSales("edit.a");
        String b = createSales("edit.b");
        String aMobile = JSON.readTree(read(a)).get("mobile").asString();
        int vb = JSON.readTree(read(b)).get("version").asInt();

        edit(b, ADMIN_TOKEN, "{\"version\":%d,\"firstName\":\"X\"}".formatted(vb + 5)).andExpect(status().isConflict());
        edit(b, ADMIN_TOKEN, "{\"version\":%d,\"firstName\":\"Bee\",\"mobile\":\"%s\"}".formatted(vb, aMobile))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("An employee with this mobile already exists."));
        assertThat(IDP.names).doesNotContainKey(idpSubject(b));   // the row failed first, Auth0 untouched
        edit(b, ADMIN_TOKEN, "{\"version\":%d,\"pan\":\"AAACX1234Z\"}".formatted(vb)).andExpect(status().isBadRequest());   // company PAN
        edit(b, ADMIN_TOKEN, "{\"version\":%d,\"firstName\":\"  \"}".formatted(vb)).andExpect(status().isBadRequest());
        edit(b, ADMIN_TOKEN, "{\"firstName\":\"X\"}").andExpect(status().isBadRequest());   // version required
        edit(b, token(List.of("MANAGER"), List.of("employees.read")), "{\"version\":%d,\"firstName\":\"X\"}".formatted(vb))
                .andExpect(status().isForbidden());

        IDP.down = true;
        try {
            edit(b, ADMIN_TOKEN, "{\"version\":%d,\"firstName\":\"Down\"}".formatted(vb)).andExpect(status().isBadGateway());
        } finally { IDP.down = false; }
        assertThat(JSON.readTree(read(b)).get("firstName").asString()).isEqualTo("Sam");   // rolled back with Auth0
    }

    private org.springframework.test.web.servlet.ResultActions resetOtp(String id, String token, String body) throws Exception {
        var r = post("/api/v1/admin/employees/" + id + "/reset-otp").header("Authorization", token);
        return mvc.perform(body == null ? r : r.contentType("application/json").content(body));
    }

    @Test
    void resetOtpRemovesTheEnrolmentsEndsSessionsAndIsAudited() throws Exception {   // D-392, 2.0 §2A step 6
        String id = createSales("otp.user");
        String sub = idpSubject(id);
        IDP.signIn(sub);
        jobs.sync();   // ACTIVE: only a signed-in employee has an OTP app enrolled
        resetOtp(id, ADMIN_TOKEN, "{\"reason\":\"Lost phone\"}").andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        // After create's scope push (2.2-R3): sessions ended first, then factors removed (D-448: the protective call first).
        assertThat(IDP.calls.stream().filter(c -> c.endsWith(sub)).toList()).containsExactly("setScope:" + sub, "logout:" + sub, "resetMfa:" + sub);
        var audit = jdbc.queryForMap("SELECT reason, outcome FROM audit_event WHERE entity_id = ?::uuid AND action = 'EMPLOYEE_OTP_RESET'", id);
        assertThat(audit).containsEntry("reason", "Lost phone").containsEntry("outcome", "SUCCESS");
        mvc.perform(get("/api/v1/admin/employees/" + id).header("Authorization", ADMIN_TOKEN)).andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void resetOtpNeedsAReasonStepUpAdminAndNotYourself() throws Exception {
        String id = createSales("otp.guard");
        resetOtp(id, ADMIN_TOKEN, null).andExpect(status().isBadRequest());
        resetOtp(id, ADMIN_TOKEN, "{\"reason\":\" \"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("A reason is required."));

        String stale = "Bearer " + TestSupport.sign(TestSupport.claims(ADMIN, List.of("ADMIN"), List.of("employees.read", "employees.manage"))
                .claim(com.quantumclk.erp.access.security.StepUp.MFA_TIME_CLAIM, java.time.Instant.now().minusSeconds(600).getEpochSecond()).build());
        resetOtp(id, stale, "{\"reason\":\"x\"}").andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));
        resetOtp(id, token(List.of("MANAGER"), List.of("employees.read")), "{\"reason\":\"x\"}").andExpect(status().isForbidden());

        String self = "Bearer " + TestSupport.sign(TestSupport.claims(idpSubject(id), List.of("ADMIN"),
                List.of("employees.read", "employees.manage")).build());
        resetOtp(id, self, "{\"reason\":\"x\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("You can't reset your own OTP; ask another administrator."));

        IDP.down = true;
        try {
            resetOtp(id, ADMIN_TOKEN, "{\"reason\":\"x\"}").andExpect(status().isBadGateway()).andExpect(jsonPath("$.code").value("UPSTREAM_FAILED"));
        } finally { IDP.down = false; }
        String sub = idpSubject(id);
        // nothing reached Auth0 beyond create's scope push (2.2-R3)
        assertThat(IDP.calls.stream().filter(c -> c.endsWith(sub)).toList()).containsExactly("setScope:" + sub);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_event WHERE entity_id = ?::uuid AND action = 'EMPLOYEE_OTP_RESET'",
                Integer.class, id)).isZero();
    }

    @Test
    void auditViewShowsWhoDidWhatAndWhyAndIsAdminOnly() throws Exception {
        String id = createSales("audit.user");
        mvc.perform(patch("/api/v1/admin/employees/" + id + "/status").header("Authorization", ADMIN_TOKEN)
                .contentType("application/json").content("{\"active\":false,\"reason\":\"Contract ended\"}")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/audit?entityId=" + id).header("Authorization", ADMIN_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4))   // created, assignment (2.2-R3), invited, deactivated
                .andExpect(jsonPath("$.items[0].action").value("EMPLOYEE_DEACTIVATED"))
                .andExpect(jsonPath("$.items[0].reason").value("Contract ended"));
        mvc.perform(get("/api/v1/admin/audit").header("Authorization", token(List.of("MANAGER"), List.of("employees.read"))))
                .andExpect(status().isForbidden());
    }
}
