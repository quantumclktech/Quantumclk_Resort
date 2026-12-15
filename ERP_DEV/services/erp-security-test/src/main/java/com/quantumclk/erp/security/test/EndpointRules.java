package com.quantumclk.erp.security.test;

import com.quantumclk.erp.security.PublicEndpoint;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Build rules for every service (2.2-R2, D-230, D-421, ADR-007 §1). A service runs them on its own classes in one test
 * ({@code EndpointRulesTest}); a broken rule fails the build.
 * <ol>
 *   <li>Every request-mapping method of a {@code @RestController} has {@code @PreAuthorize} (method or class) or
 *       {@link PublicEndpoint}.</li>
 *   <li>No {@code @PreAuthorize} checks a role name ({@code hasRole}, {@code hasAnyRole}): permissions only.</li>
 *   <li>No filter chain checks a role name ({@code .hasRole(..)} / {@code .hasAnyRole(..)}, servlet or WebFlux).</li>
 * </ol>
 */
public final class EndpointRules {

    private EndpointRules() { }

    /** The service's production classes only (tests may build anything). */
    public static JavaClasses productionClasses(String basePackage) {
        return new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS).importPackages(basePackage);
    }

    /** Runs all three rules; throws an AssertionError that lists every offending method or call. */
    public static void check(JavaClasses classes) {
        EVERY_ENDPOINT_IS_CHECKED.check(classes);
        NO_ROLE_NAME_IN_PRE_AUTHORIZE.check(classes);
        NO_ROLE_NAME_ON_CLASSES.check(classes);
        NO_ROLE_NAME_IN_FILTER_CHAINS.check(classes);
    }

    static final DescribedPredicate<JavaMethod> ENDPOINT = DescribedPredicate.describe("request mappings of a @RestController",
            m -> m.getOwner().isAnnotatedWith(RestController.class)
                    && (m.isAnnotatedWith(RequestMapping.class) || m.isMetaAnnotatedWith(RequestMapping.class)));

    public static final ArchRule EVERY_ENDPOINT_IS_CHECKED = methods().that(ENDPOINT)
            .should(new ArchCondition<>("have @PreAuthorize or @PublicEndpoint") {
                @Override
                public void check(JavaMethod m, ConditionEvents events) {
                    boolean ok = m.isAnnotatedWith(PreAuthorize.class) || m.getOwner().isAnnotatedWith(PreAuthorize.class)
                            || m.isAnnotatedWith(PublicEndpoint.class) || m.getOwner().isAnnotatedWith(PublicEndpoint.class);
                    if (!ok) events.add(SimpleConditionEvent.violated(m, m.getFullName() + " has no @PreAuthorize or @PublicEndpoint"));
                }
            })
            .allowEmptyShould(true);

    public static final ArchRule NO_ROLE_NAME_IN_PRE_AUTHORIZE = methods()
            .should(new ArchCondition<>("not check a role name in @PreAuthorize") {
                @Override
                public void check(JavaMethod m, ConditionEvents events) {
                    expression(m).filter(EndpointRules::checksRole).ifPresent(e ->
                            events.add(SimpleConditionEvent.violated(m, m.getFullName() + " checks a role name: " + e)));
                }
            })
            .allowEmptyShould(true);

    // Named as strings: the WebFlux class must not be loaded in servlet services (and vice versa).
    static final String SERVLET_URL = "org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer$AuthorizedUrl";
    static final String REACTIVE_URL = "org.springframework.security.config.web.server.ServerHttpSecurity$AuthorizeExchangeSpec$Access";

    public static final ArchRule NO_ROLE_NAME_IN_FILTER_CHAINS = noClasses()
            .should().callMethod(SERVLET_URL, "hasRole", "java.lang.String")
            .orShould().callMethod(SERVLET_URL, "hasAnyRole", "[Ljava.lang.String;")
            .orShould().callMethod(REACTIVE_URL, "hasRole", "java.lang.String")
            .orShould().callMethod(REACTIVE_URL, "hasAnyRole", "[Ljava.lang.String;")
            .because("access checks use permissions only (ADR-007, D-420)")
            .allowEmptyShould(true);

    /** The method's own @PreAuthorize expression (class-level ones: {@link #NO_ROLE_NAME_ON_CLASSES}). */
    private static Optional<String> expression(JavaMethod m) {
        if (m.isAnnotatedWith(PreAuthorize.class)) return Optional.of(m.getAnnotationOfType(PreAuthorize.class).value());
        return Optional.empty();
    }

    static boolean checksRole(String expression) {
        return expression.contains("hasRole(") || expression.contains("hasAnyRole(");
    }

    /** Class-level @PreAuthorize is checked separately (methods() does not see it). */
    public static final ArchRule NO_ROLE_NAME_ON_CLASSES = classes()
            .should(new ArchCondition<>("not check a role name in a class-level @PreAuthorize") {
                @Override
                public void check(JavaClass c, ConditionEvents events) {
                    if (c.isAnnotatedWith(PreAuthorize.class) && checksRole(c.getAnnotationOfType(PreAuthorize.class).value()))
                        events.add(SimpleConditionEvent.violated(c, c.getName() + " checks a role name: " + c.getAnnotationOfType(PreAuthorize.class).value()));
                }
            })
            .allowEmptyShould(true);
}
