package com.quantumclk.erp.access.security;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Step-up check for risky actions (2.0 plan §2A, D-191): deactivate/reactivate, role change, Reset OTP, bootstrap and
 * last-admin operations, later permission grants (2.2). The caller's access token must say when this sign-in passed an
 * OTP ({@value #MFA_TIME_CLAIM}, epoch seconds, set by the Auth0 staff-login Action) and that must be at most 5 minutes
 * ago; otherwise {@link StepUpRequiredException}. Auth0 keeps the standard {@code amr}/{@code auth_time} out of access
 * tokens, so they can't be used (found by the 2.0-I9a browser test, Q-211). Applied to those endpoints in 2.0-I4.
 */
@Component
public class StepUp {

    public static final String MFA_TIME_CLAIM = "https://goldenhills/mfa_time";
    static final Duration MAX_AGE = Duration.ofMinutes(5);
    /** Same tolerance as the token checks: a sign-in time slightly in the future is clock drift, not fraud. */
    static final Duration SKEW = Duration.ofSeconds(60);

    private final Clock clock;

    @Autowired
    public StepUp() {
        this(Clock.systemUTC());
    }

    StepUp(Clock clock) {
        this.clock = clock;
    }

    public void require(Jwt token) {
        if (!(token.getClaims().get(MFA_TIME_CLAIM) instanceof Number n)) {
            throw new StepUpRequiredException();
        }
        Instant signedIn = Instant.ofEpochSecond(n.longValue());
        Instant now = clock.instant();
        if (signedIn.isBefore(now.minus(MAX_AGE)) || signedIn.isAfter(now.plus(SKEW))) {
            throw new StepUpRequiredException();
        }
    }
}
