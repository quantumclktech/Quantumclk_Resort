package com.quantumclk.erp.access.employee;

import com.quantumclk.erp.access.identity.IdentityAdmin.UserState;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** The status rule of 2.0 §2A / D-393, without Auth0 or a database. */
class DeriveStatusTest {

    private static final Instant SENT = Instant.parse("2026-12-01T10:00:00Z");

    private static UserState user(boolean enabled, int logins, Instant reset) {
        return new UserState("auth0|1", "a@example.test", enabled, true, logins, reset);
    }

    private static String derive(String current, UserState u, Duration sinceInvite) {
        return EmployeeService.derive(current, SENT, u, SENT.plus(sinceInvite));
    }

    @Test
    void invitedStaysInvitedUntilTheLinkIsUsedOrExpires() {
        assertThat(derive("INVITED", user(true, 0, null), Duration.ofHours(71))).isEqualTo("INVITED");
        assertThat(derive("INVITED", user(true, 0, null), Duration.ofHours(73))).isEqualTo("INVITE_EXPIRED");
        assertThat(derive("INVITED", user(true, 0, SENT.plusSeconds(60)), Duration.ofHours(1))).isEqualTo("PASSWORD_SET");
    }

    @Test
    void passwordSetIsNotExpiredAndBecomesActiveOnFirstSignIn() {
        assertThat(derive("PASSWORD_SET", user(true, 0, SENT.plusSeconds(60)), Duration.ofDays(10))).isEqualTo("PASSWORD_SET");
        assertThat(derive("PASSWORD_SET", user(true, 1, SENT.plusSeconds(60)), Duration.ofDays(10))).isEqualTo("ACTIVE");
    }

    @Test
    void aPasswordSetBeforeTheLatestInviteDoesNotCount() {
        assertThat(derive("INVITED", user(true, 0, SENT.minusSeconds(60)), Duration.ofHours(1))).isEqualTo("INVITED");
    }

    @Test
    void disabledWinsAndActiveIsNeverDemoted() {
        assertThat(derive("PASSWORD_SET", user(false, 0, SENT.plusSeconds(60)), Duration.ofHours(1))).isEqualTo("DISABLED");
        assertThat(derive("ACTIVE", user(true, 0, null), Duration.ofDays(30))).isEqualTo("ACTIVE");
        assertThat(derive("INVITE_EMAIL_FAILED", user(true, 0, null), Duration.ofDays(30))).isEqualTo("INVITE_EMAIL_FAILED");
    }

    @Test
    void rowsInvitedBeforeV6NeverExpireOnTheirOwn() {
        assertThat(EmployeeService.derive("INVITED", null, user(true, 0, null), SENT.plus(Duration.ofDays(30)))).isEqualTo("INVITED");
        assertThat(EmployeeService.derive("INVITED", null, user(true, 0, SENT), SENT)).isEqualTo("PASSWORD_SET");
    }
}
