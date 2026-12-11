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
 * need an OTP from the last 5 minutes. The Auth0 staff-login Action puts the OTP time in https://goldenhills/mfa_time
 * (Auth0 keeps amr/auth_time out of access tokens, Q-211).
 */
class StepUpTest {

    static final Instant NOW = Instant.parse("2026-12-02T10:00:00Z");
    static final StepUp STEP_UP = new StepUp(Clock.fixed(NOW, ZoneOffset.UTC));

    static Jwt token(List<String> amr, Instant mfaTime) {
        Jwt.Builder b = Jwt.withTokenValue("t").header("alg", "none").subject("auth0|admin").issuedAt(NOW);
        if (amr != null) b.claim("amr", amr);
        if (mfaTime != null && amr != null && amr.contains("mfa")) b.claim(StepUp.MFA_TIME_CLAIM, mfaTime.getEpochSecond());
        return b.build();
    }

    @Test
    void theStandardAmrAndAuthTimeAloneAreNotEnough() {
        // What a real Auth0 access token would need but never has: only the Action's claim counts.
        Jwt standardOnly = Jwt.withTokenValue("t").header("alg", "none").subject("auth0|admin").issuedAt(NOW)
                .claim("amr", List.of("mfa")).claim("auth_time", NOW.getEpochSecond()).build();
        assertThatThrownBy(() -> STEP_UP.require(standardOnly)).isInstanceOf(StepUpRequiredException.class);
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
