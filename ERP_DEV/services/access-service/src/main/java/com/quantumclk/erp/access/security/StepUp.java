package com.quantumclk.erp.access.security;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Step-up check for risky actions (2.0 plan §2A, D-191): deactivate/reactivate, role change, Reset OTP, bootstrap and
 * last-admin operations, later permission grants (2.2). The caller's token must show an OTP ({@code amr} contains
 * {@code mfa}) at a sign-in ({@code auth_time}) at most 5 minutes old; otherwise {@link StepUpRequiredException}.
 * Applied to those endpoints in 2.0-I4.
 */
@Component
public class StepUp {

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
        List<String> amr = token.getClaimAsStringList("amr");
        Object authTime = token.getClaims().get("auth_time");
        if (amr == null || !amr.contains("mfa") || !(authTime instanceof Number n)) {
            throw new StepUpRequiredException();
        }
        Instant signedIn = Instant.ofEpochSecond(n.longValue());
        Instant now = clock.instant();
        if (signedIn.isBefore(now.minus(MAX_AGE)) || signedIn.isAfter(now.plus(SKEW))) {
            throw new StepUpRequiredException();
        }
    }
}
