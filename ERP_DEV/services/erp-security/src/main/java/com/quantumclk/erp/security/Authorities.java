package com.quantumclk.erp.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Token claims → Spring authorities. Permissions become {@code PERM_x} and are the only thing access checks use
 * (ADR-007 §1). Job roles become {@code ROLE_x} for display in {@code /api/v1/me} only; {@code hasRole} is banned by
 * the endpoint rules (erp-security-test).
 */
public final class Authorities {

    public static final String PERMISSION_PREFIX = "PERM_";
    public static final String ROLE_PREFIX = "ROLE_";

    private Authorities() { }

    public static JwtAuthenticationConverter converter() {
        JwtAuthenticationConverter c = new JwtAuthenticationConverter();
        c.setJwtGrantedAuthoritiesConverter(Authorities::of);
        return c;
    }

    public static Collection<GrantedAuthority> of(Jwt jwt) {
        Collection<GrantedAuthority> out = new ArrayList<>();
        list(jwt, TokenRules.ROLES_CLAIM).forEach(r -> out.add(new SimpleGrantedAuthority(ROLE_PREFIX + r)));
        list(jwt, TokenRules.PERMISSIONS_CLAIM).forEach(p -> out.add(new SimpleGrantedAuthority(PERMISSION_PREFIX + p)));
        return out;
    }

    private static List<String> list(Jwt jwt, String claim) {
        List<String> v = jwt.getClaimAsStringList(claim);
        return v != null ? v : List.of();
    }
}
