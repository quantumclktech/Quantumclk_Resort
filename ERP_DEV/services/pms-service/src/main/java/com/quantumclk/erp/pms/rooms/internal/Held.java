package com.quantumclk.erp.pms.rooms.internal;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Set;
import java.util.stream.Collectors;

/** The signed-in caller's permission codes (authorities PERM_x → x); empty outside a request (jobs, tests, seed). */
final class Held {
    private Held() {}

    static Set<String> now() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return Set.of();
        return auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).filter(a -> a.startsWith("PERM_"))
                .map(a -> a.substring(5)).collect(Collectors.toUnmodifiableSet());
    }
}
