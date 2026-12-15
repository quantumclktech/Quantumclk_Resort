package com.quantumclk.erp.security.test;

import com.nimbusds.jose.jwk.RSAKey;
import com.quantumclk.erp.security.Scope;
import com.quantumclk.erp.security.TokenRules;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A scoped test token survives signing and the production decoder, and Scope reads it back (2.2-R3). */
class TestTokensTest {

    private static final RSAKey KEY = TestTokens.newKey();

    @Test
    void scopedTokensCarryPropertyAndDepartments() {
        var claims = TestTokens.scoped(TestTokens.claims("auth0|7", TokenRules.STAFF_AUDIENCE, "erp-web"), "GHR", "SALES", "ADMIN");
        var jwt = TestTokens.decoder(KEY, TokenRules.STAFF_AUDIENCE, List.of("erp-web")).decode(TestTokens.sign(claims.build(), KEY));
        Scope scope = Scope.of(jwt);
        assertThat(scope.subject()).isEqualTo("auth0|7");
        assertThat(scope.property()).isEqualTo("GHR");
        assertThat(scope.departments()).containsExactly("SALES", "ADMIN");
    }

    @Test
    void unscopedTokensHaveNoScope() {
        var claims = TestTokens.claims("auth0|7", TokenRules.STAFF_AUDIENCE, "erp-web");
        var jwt = TestTokens.decoder(KEY, TokenRules.STAFF_AUDIENCE, List.of("erp-web")).decode(TestTokens.sign(claims.build(), KEY));
        assertThat(Scope.of(jwt).hasProperty()).isFalse();
        assertThat(Scope.of(jwt).departments()).isEmpty();
    }
}
