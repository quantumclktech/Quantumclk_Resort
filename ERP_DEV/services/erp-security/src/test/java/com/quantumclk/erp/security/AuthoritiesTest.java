package com.quantumclk.erp.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AuthoritiesTest {

    @Test
    void rolesBecomeRoleAndPermissionsBecomePerm() {
        var jwt = TokenRulesTest.token(b -> b.claim(TokenRules.ROLES_CLAIM, List.of("ADMIN"))
                .claim("permissions", List.of("employees.read", "audit.read")));
        assertThat(Authorities.of(jwt)).map(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_ADMIN", "PERM_employees.read", "PERM_audit.read");
    }

    @Test
    void missingClaimsGiveNoAuthorities() {
        assertThat(Authorities.of(TokenRulesTest.token(b -> b))).isEmpty();
        // Spring Security 7 adds its own FACTOR_BEARER authority; no ROLE_ or PERM_ may appear.
        assertThat(Authorities.converter().convert(TokenRulesTest.token(b -> b)).getAuthorities())
                .map(GrantedAuthority::getAuthority).noneMatch(a -> a.startsWith("ROLE_") || a.startsWith("PERM_"));
    }
}
