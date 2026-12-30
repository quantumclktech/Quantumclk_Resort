package com.quantumclk.erp.pms.shared;

import com.quantumclk.erp.security.TokenRules;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Who is acting: the Auth0 subject and the name from the token (D-483) for histories and the audit log; no other personal data. */
public record Actor(String sub, String label) {

    public static Actor of(Authentication auth) {
        if (auth instanceof JwtAuthenticationToken t) {
            Jwt jwt = t.getToken();
            String label = firstNonBlank(jwt.getClaimAsString(TokenRules.NAME_CLAIM), jwt.getSubject());
            return new Actor(jwt.getSubject(), label.length() > 100 ? label.substring(0, 100) : label);
        }
        throw new IllegalStateException("No staff token");
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) if (v != null && !v.isBlank()) return v;
        return "unknown";
    }
}
