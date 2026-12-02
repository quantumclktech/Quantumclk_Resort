package com.quantumclk.erp.access.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Step-up for risky actions (2.0 plan §2A, D-191): deactivate/reactivate, role change, Reset OTP, last-admin operations
 * need an OTP from the last 5 minutes. Auth0 puts "mfa" in amr and the sign-in time in auth_time.
 */
class StepUpTest {

    static final Instant NOW = Instant.parse("2026-12-02T10:00:00Z");
    static final StepUp STEP_UP = new StepUp(Clock.fixed(NOW, ZoneOffset.UTC));

    static Jwt token(List<String> amr, Instant authTime) {
        Jwt.Builder b = Jwt.withTokenValue("t").header("alg", "none").subject("auth0|admin").issuedAt(NOW);
        if (amr != null) b.claim("amr", amr);
        if (authTime != null) b.claim("auth_time", authTime.getEpochSecond());
        return b.build();
    }

    @Test
    void freshOtpPasses() {
        assertThatCode(() -> STEP_UP.require(token(List.of("pwd", "mfa"), NOW.minusSeconds(60)))).doesNotThrowAnyException();
        assertThatCode(() -> STEP_UP.require(token(List.of("mfa"), NOW.minusSeconds(300)))).doesNotThrowAnyException();
    }

    @Test
    void otpOlderThanFiveMinutesIsRefused() {
        assertThatThrownBy(() -> STEP_UP.require(token(List.of("mfa"), NOW.minusSeconds(301)))).isInstanceOf(StepUpRequiredException.class);
    }

    @Test
    void noOtpInThisSignInIsRefused() {
        assertThatThrownBy(() -> STEP_UP.require(token(List.of("pwd"), NOW.minusSeconds(10)))).isInstanceOf(StepUpRequiredException.class);
        assertThatThrownBy(() -> STEP_UP.require(token(null, NOW.minusSeconds(10)))).isInstanceOf(StepUpRequiredException.class);
    }

    @Test
    void missingOrFutureAuthTimeIsRefused() {
        assertThatThrownBy(() -> STEP_UP.require(token(List.of("mfa"), null))).isInstanceOf(StepUpRequiredException.class);
        // a clock skew of up to 60 s is tolerated, more is not
        assertThatCode(() -> STEP_UP.require(token(List.of("mfa"), NOW.plusSeconds(30)))).doesNotThrowAnyException();
        assertThatThrownBy(() -> STEP_UP.require(token(List.of("mfa"), NOW.plusSeconds(120)))).isInstanceOf(StepUpRequiredException.class);
    }
}
