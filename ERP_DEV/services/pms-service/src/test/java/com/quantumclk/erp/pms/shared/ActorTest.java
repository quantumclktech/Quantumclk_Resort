package com.quantumclk.erp.pms.shared;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import static org.assertj.core.api.Assertions.assertThat;

/** The name people see in room history, "Cleaned by" and "changed by" (Q-221, D-483). */
class ActorTest {

    private static Actor actor(String name) {
        Jwt.Builder jwt = Jwt.withTokenValue("t").header("alg", "RS256").subject("auth0|65ab");
        if (name != null) jwt.claim("https://goldenhills/name", name);
        return Actor.of(new JwtAuthenticationToken(jwt.build()));
    }

    @Test
    void theNameComesFromTheTokenAndTheSubjectIsKept() {
        assertThat(actor("Lata K")).isEqualTo(new Actor("auth0|65ab", "Lata K"));
    }

    @Test
    void aTokenWithoutANameFallsBackToTheSubject() {   // tokens from before the Action is deployed
        assertThat(actor(null).label()).isEqualTo("auth0|65ab");
        assertThat(actor("  ").label()).isEqualTo("auth0|65ab");
    }

    @Test
    void aLongNameFitsTheColumn() {
        assertThat(actor("x".repeat(180)).label()).hasSize(100);
    }
}
