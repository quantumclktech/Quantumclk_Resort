package com.quantumclk.erp.access;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 2.2-R5 slice 3 (plan §3.4, D-434): a role change, a department change or a Reset OTP writes
 * {@code erp:permchanged:<sub>} = the change time (epoch seconds) with a 6-minute TTL, so the gateway refuses the
 * person's older access token at the next call. Best effort: a Redis failure never undoes the change.
 */
class PermChangeMarkerTest extends IdentityStack {

    private static final Duration TTL = Duration.ofMinutes(6);

    private String createSales(String username) throws Exception {
        String body = """
                {"firstName":"Mia","lastName":"Das","email":"%s@example.test","username":"%s","mobile":"+9195%08d","jobRole":"SALES_EXECUTIVE","pan":"%s"}"""
                .formatted(username, username, Math.abs(username.hashCode()) % 100000000, TestSupport.pan(username));
        String r = mvc.perform(post("/api/v1/admin/employees").header("Authorization", ADMIN_TOKEN)
                        .header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json").content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(r).get("id").asString();
    }

    /** The marker value is a time between {@code from} and now, in epoch seconds. */
    private static void verifyMarker(String sub, long from) {
        verify(TestSupport.REDIS).set(eq("erp:permchanged:" + sub), argThat(v -> {
            long at = Long.parseLong(v);
            return at >= from && at <= Instant.now().getEpochSecond();
        }), eq(TTL));
    }

    @Test
    void roleChangeWritesTheMarker() throws Exception {
        String id = createSales("mark.role");
        String sub = idpSubject(id);
        long from = Instant.now().getEpochSecond();
        mvc.perform(put("/api/v1/admin/employees/" + id + "/role").header("Authorization", ADMIN_TOKEN)
                        .contentType("application/json").content("{\"role\":\"SALES_ADMIN\",\"reason\":\"Promoted\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.jobRole").value("SALES_ADMIN"));
        verifyMarker(sub, from);
    }

    @Test
    void departmentChangeWritesTheMarker() throws Exception {
        String id = createSales("mark.dept");
        String sub = idpSubject(id);
        long from = Instant.now().getEpochSecond();
        mvc.perform(put("/api/v1/admin/employees/" + id + "/assignment").header("Authorization", ADMIN_TOKEN)
                        .contentType("application/json")
                        .content("{\"primaryDepartment\":\"SALES\",\"departments\":[\"MEMBERSHIP\"],\"reason\":\"Covers memberships\"}"))
                .andExpect(status().isOk());
        verifyMarker(sub, from);
    }

    @Test
    void resetOtpWritesTheMarker() throws Exception {
        String id = createSales("mark.otp");
        String sub = idpSubject(id);
        long from = Instant.now().getEpochSecond();
        mvc.perform(post("/api/v1/admin/employees/" + id + "/reset-otp").header("Authorization", ADMIN_TOKEN)
                        .contentType("application/json").content("{\"reason\":\"Lost phone\"}"))
                .andExpect(status().isOk());
        verifyMarker(sub, from);
    }

    @Test
    void creatingAnEmployeeWritesNoMarker() throws Exception {
        String sub = idpSubject(createSales("mark.none"));
        verify(TestSupport.REDIS, never()).set(eq("erp:permchanged:" + sub), anyString(), eq(TTL));
    }

    @Test
    void aRedisFailureDoesNotUndoTheChange() throws Exception {
        String id = createSales("mark.down");
        String sub = idpSubject(id);
        doThrow(new RedisConnectionFailureException("down"))
                .when(TestSupport.REDIS).set(eq("erp:permchanged:" + sub), anyString(), eq(TTL));
        mvc.perform(put("/api/v1/admin/employees/" + id + "/role").header("Authorization", ADMIN_TOKEN)
                        .contentType("application/json").content("{\"role\":\"SALES_ADMIN\",\"reason\":\"Promoted\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.jobRole").value("SALES_ADMIN"));
        assertThat(jdbc.queryForObject("SELECT job_role FROM employee WHERE id = ?::uuid", String.class, id)).isEqualTo("SALES_ADMIN");
        assertThat(IDP.loggedOut).contains(sub);   // the sessions still end
    }
}
