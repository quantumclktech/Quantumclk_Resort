package com.quantumclk.erp.security;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 2.2-R3 plan §3.3, D-422: scope comes only from the validated token; out of scope = OutOfScopeException (404). */
class ScopeTest {

    private static Scope scoped() {
        return Scope.of(TokenRulesTest.token(b -> b.claim(TokenRules.PROPERTY_CLAIM, "GHR")
                .claim(TokenRules.DEPARTMENTS_CLAIM, List.of("SALES", "MEMBERSHIP"))));
    }

    @Test
    void readsSubjectPropertyAndDepartments() {
        Scope s = scoped();
        assertThat(s.subject()).isEqualTo("auth0|1");
        assertThat(s.property()).isEqualTo("GHR");
        assertThat(s.departments()).containsExactlyInAnyOrder("SALES", "MEMBERSHIP");
        assertThat(s.hasProperty()).isTrue();
        assertThat(s.inProperty("GHR")).isTrue();
        assertThat(s.inDepartment("SALES")).isTrue();
        assertThat(s.inDepartment("HOUSEKEEPING")).isFalse();
        assertThat(s.owns("auth0|1")).isTrue();
    }

    @Test
    void missingClaimsGiveAnEmptyScopeThatMatchesNothing() {
        Scope s = Scope.of(TokenRulesTest.token(b -> b));
        assertThat(s.hasProperty()).isFalse();
        assertThat(s.property()).isNull();
        assertThat(s.departments()).isEmpty();
        assertThat(s.inProperty(null)).isFalse();
        assertThat(s.inProperty("GHR")).isFalse();
        assertThatThrownBy(() -> s.requireProperty("GHR")).isInstanceOf(OutOfScopeException.class);
        assertThatThrownBy(() -> s.requireDepartment("SALES")).isInstanceOf(OutOfScopeException.class);
    }

    @Test
    void requireChecksThrowOnlyOutsideTheScope() {
        Scope s = scoped();
        assertThatCode(() -> s.requireProperty("GHR")).doesNotThrowAnyException();
        assertThatCode(() -> s.requireDepartment("MEMBERSHIP")).doesNotThrowAnyException();
        assertThatCode(() -> s.requireOwner("auth0|1")).doesNotThrowAnyException();
        assertThatThrownBy(() -> s.requireProperty("OTHER")).isInstanceOf(OutOfScopeException.class);
        assertThatThrownBy(() -> s.requireDepartment("ACCOUNTS")).isInstanceOf(OutOfScopeException.class);
        assertThatThrownBy(() -> s.requireOwner("auth0|2")).isInstanceOf(OutOfScopeException.class);
        assertThatThrownBy(() -> s.requireOwner(null)).isInstanceOf(OutOfScopeException.class);
    }

    @Test
    void claimsOfTheWrongTypeGiveAnEmptyScopeWithoutFailing() {
        Scope s = Scope.of(TokenRulesTest.token(b -> b.claim(TokenRules.PROPERTY_CLAIM, List.of("GHR"))
                .claim(TokenRules.DEPARTMENTS_CLAIM, "SALES")));
        assertThat(s.hasProperty()).isFalse();
        assertThat(s.departments()).isEmpty();
    }

    @Test
    void blankAndNonTextDepartmentsAreIgnoredAndTheSetCannotBeChanged() {
        Scope s = Scope.of(TokenRulesTest.token(b -> b.claim(TokenRules.PROPERTY_CLAIM, " ")
                .claim(TokenRules.DEPARTMENTS_CLAIM, List.of("SALES", "", 7))));
        assertThat(s.hasProperty()).isFalse();
        assertThat(s.departments()).containsExactly("SALES");
        assertThatThrownBy(() -> s.departments().add("ADMIN")).isInstanceOf(UnsupportedOperationException.class);
    }
}
