package com.quantumclk.erp.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;
import java.util.function.UnaryOperator;

import static org.assertj.core.api.Assertions.assertThat;

class TokenRulesTest {

    static final String ISSUER = "https://test-tenant.example/";
    static final OAuth2TokenValidator<Jwt> STAFF = TokenRules.validator(ISSUER, "erp-api", List.of(" erp-web ", ""));

    static Jwt token(UnaryOperator<Jwt.Builder> change) {
        Instant now = Instant.now();
        Jwt.Builder b = Jwt.withTokenValue("t").header("alg", "RS256")
                .issuer(ISSUER).subject("auth0|1").audience(List.of("erp-api")).claim("azp", "erp-web")
                .issuedAt(now).expiresAt(now.plusSeconds(300));
        return change.apply(b).build();
    }

    static boolean ok(OAuth2TokenValidator<Jwt> v, Jwt jwt) {
        return !v.validate(jwt).hasErrors();
    }

    @Test
    void acceptsAValidStaffToken() {
        assertThat(ok(STAFF, token(b -> b))).isTrue();
    }

    @Test
    void expiryAllowsSixtySecondsOfClockSkewAndNoMore() {
        Instant now = Instant.now();
        assertThat(ok(STAFF, token(b -> b.issuedAt(now.minusSeconds(600)).expiresAt(now.minusSeconds(30))))).isTrue();
        assertThat(ok(STAFF, token(b -> b.issuedAt(now.minusSeconds(600)).expiresAt(now.minusSeconds(90))))).isFalse();
    }

    @Test
    void refusesAnotherIssuer() {
        assertThat(ok(STAFF, token(b -> b.issuer("https://someone-else.example/")))).isFalse();
    }

    @Test
    void refusesTheGuestAudience() {
        assertThat(ok(STAFF, token(b -> b.audience(List.of("guest-api"))))).isFalse();
    }

    @Test
    void refusesAnAppThatIsNotAllowed() {
        assertThat(ok(STAFF, token(b -> b.claim("azp", "guest-web")))).isFalse();
        assertThat(ok(STAFF, token(b -> b.claims(c -> c.remove("azp"))))).isFalse();
    }

    @Test
    void anEmptyAllowListAcceptsNothing() {
        OAuth2TokenValidator<Jwt> none = TokenRules.validator(ISSUER, "erp-api", List.of("", "  "));
        assertThat(ok(none, token(b -> b))).isFalse();
    }

    @Test
    void jwksIsUnderTheIssuer() {
        assertThat(TokenRules.jwksUri(ISSUER)).isEqualTo("https://test-tenant.example/.well-known/jwks.json");
    }
}
