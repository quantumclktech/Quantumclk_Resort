package com.quantumclk.erp.security.test;

import com.quantumclk.erp.security.PublicEndpoint;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The rules catch what they should and nothing else (example classes below; D-421). */
class EndpointRulesTest {

    static void check(Class<?>... classes) {
        EndpointRules.check(new ClassFileImporter().importClasses(classes));
    }

    @Test
    void checkedAndPublicEndpointsPass() {
        assertThatCode(() -> check(Good.class, GoodClassLevel.class, GoodChain.class)).doesNotThrowAnyException();
    }

    @Test
    void anEndpointWithoutACheckFails() {
        assertThatThrownBy(() -> check(Unchecked.class)).hasMessageContaining("Unchecked.open()").hasMessageContaining("no @PreAuthorize");
    }

    @Test
    void aRoleNameInPreAuthorizeFails() {
        assertThatThrownBy(() -> check(RoleOnMethod.class)).hasMessageContaining("checks a role name");
        assertThatThrownBy(() -> check(RoleOnClass.class)).hasMessageContaining("checks a role name");
    }

    @Test
    void aRoleNameInAFilterChainFails() {
        assertThatThrownBy(() -> check(RoleChain.class)).hasMessageContaining("hasRole");
        assertThatThrownBy(() -> check(AnyRoleChain.class)).hasMessageContaining("hasAnyRole");
    }

    // --- example classes -----------------------------------------------------------------------------------------

    @RestController
    @RequestMapping("/good")
    static class Good {
        @GetMapping @PreAuthorize("hasAuthority('PERM_x.read')") String read() { return ""; }
        @PostMapping @PublicEndpoint(reason = "example") String open() { return ""; }
        @GetMapping("/me") @PreAuthorize("isAuthenticated()") String me() { return ""; }
        String notAnEndpoint() { return ""; }
    }

    @RestController
    @PreAuthorize("hasAuthority('PERM_x.read')")
    static class GoodClassLevel {
        @GetMapping("/a") String a() { return ""; }
    }

    static class GoodChain {
        void chain(HttpSecurity http) throws Exception {
            http.authorizeHttpRequests(a -> a.requestMatchers("/x").hasAuthority("PERM_x.read").anyRequest().authenticated());
        }
    }

    @RestController
    static class Unchecked {
        @GetMapping("/open") String open() { return ""; }
    }

    @RestController
    static class RoleOnMethod {
        @GetMapping("/r") @PreAuthorize("hasRole('ADMIN')") String r() { return ""; }
    }

    @RestController
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    static class RoleOnClass {
        @GetMapping("/r") String r() { return ""; }
    }

    static class RoleChain {
        void chain(HttpSecurity http) throws Exception {
            http.authorizeHttpRequests(a -> a.requestMatchers("/x").hasRole("ADMIN"));
        }
    }

    static class AnyRoleChain {
        void chain(HttpSecurity http) throws Exception {
            http.authorizeHttpRequests(a -> a.requestMatchers("/x").hasAnyRole("ADMIN", "MANAGER"));
        }
    }
}
