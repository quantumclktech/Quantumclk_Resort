package com.quantumclk.erp.security.test;

import com.quantumclk.erp.security.PermissionCatalog;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import org.junit.jupiter.api.DynamicTest;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Permission build rules from the catalogue (2.2-R4 plan §3.4, D-231, D-428). Each service runs them in one test class
 * ({@code PermissionRulesTest}):
 * <ol>
 *   <li>{@link #endpointsMatchCatalogue}: every {@code PERM_x} the service's compiled classes name (in
 *       {@code @PreAuthorize}, filter chains or code) is an ENFORCED catalogue permission of this service, and every
 *       ENFORCED permission of this service is named somewhere. A typo or a missing catalogue row fails the build.</li>
 *   <li>{@link #generatedChecks}: for every endpoint guarded by {@code hasAuthority('PERM_x')} a <b>denied</b> test (all
 *       catalogue permissions except x → {@link AuthorizationDeniedException}) and an <b>allowed</b> test (only x → the
 *       call gets past the check). The method is called through its Spring security proxy with empty arguments, so the
 *       real {@code @PreAuthorize} is evaluated without building valid request bodies; whatever the method itself does
 *       with empty arguments after the check is ignored and rolled back. HTTP 401/403 bodies stay covered by each
 *       service's own tests; per-role HTTP tests come in R8.</li>
 * </ol>
 */
public final class PermissionRules {

    private PermissionRules() { }

    static final Pattern PERM = Pattern.compile("PERM_([a-z]+\\.[a-z_]+)");
    static final Pattern SIMPLE = Pattern.compile("^hasAuthority\\('PERM_([a-z]+\\.[a-z_]+)'\\)$");
    /** hasAnyAuthority('PERM_a', 'PERM_b', …): the caller needs any one of them (2.2-R5, e.g. employees.manage or manage_sales). */
    static final Pattern ANY = Pattern.compile("^hasAnyAuthority\\(\\s*'PERM_[a-z]+\\.[a-z_]+'(\\s*,\\s*'PERM_[a-z]+\\.[a-z_]+')*\\s*\\)$");

    // ---- 1. endpoints ↔ catalogue ----------------------------------------------------------------------------------

    /** Throws an AssertionError listing every mismatch between the service's classes and the catalogue. */
    public static void endpointsMatchCatalogue(JavaClasses classes, String service) {
        endpointsMatchCatalogue(classes, service, PermissionCatalog.load());
    }

    static void endpointsMatchCatalogue(JavaClasses classes, String service, PermissionCatalog catalog) {
        Map<String, Set<String>> named = namedPermissions(classes);
        List<String> problems = new ArrayList<>();
        named.forEach((code, where) -> {
            Optional<PermissionCatalog.Permission> p = catalog.find(code);
            if (p.isEmpty()) problems.add("PERM_" + code + " (in " + where + ") is not in the permission catalogue");
            else if (p.get().status() != PermissionCatalog.Status.ENFORCED || !p.get().services().contains(service))
                problems.add("PERM_" + code + " (in " + where + ") is checked by " + service + " but the catalogue says "
                        + p.get().status() + " for " + p.get().services() + ": make it ENFORCED for " + service);
        });
        for (String code : catalog.enforcedBy(service))
            if (!named.containsKey(code))
                problems.add(code + " is ENFORCED for " + service + " in the catalogue but no endpoint of " + service + " checks it");
        if (!problems.isEmpty())
            throw new AssertionError("Permission catalogue and " + service + " disagree (2.2-R4, D-428):\n  - " + String.join("\n  - ", problems));
    }

    /** code → classes that name PERM_code, read from the compiled class files (annotations and string constants). */
    static Map<String, Set<String>> namedPermissions(JavaClasses classes) {
        Map<String, Set<String>> out = new TreeMap<>();
        for (JavaClass c : classes) {
            Optional<String> text = bytes(c);
            if (text.isEmpty()) continue;
            Matcher m = PERM.matcher(text.get());
            while (m.find()) out.computeIfAbsent(m.group(1), k -> new TreeSet<>()).add(c.getSimpleName());
        }
        return out;
    }

    private static Optional<String> bytes(JavaClass c) {
        return c.getSource().flatMap(s -> {
            try (InputStream in = s.getUri().toURL().openStream()) {
                // Constant-pool strings are stored as (modified) UTF-8; codes are ASCII, so Latin-1 reads them exactly.
                return Optional.of(new String(in.readAllBytes(), StandardCharsets.ISO_8859_1));
            } catch (IOException e) {
                throw new IllegalStateException("Cannot read " + c.getName(), e);
            }
        });
    }

    // ---- 2. generated denied / allowed checks ----------------------------------------------------------------------

    /** One denied and one allowed test per guarded endpoint of the context's {@code @RestController} beans. */
    public static Stream<DynamicTest> generatedChecks(ApplicationContext context) {
        return generatedChecks(context, PermissionCatalog.load());
    }

    static Stream<DynamicTest> generatedChecks(ApplicationContext context, PermissionCatalog catalog) {
        List<String> all = catalog.all().stream().map(PermissionCatalog.Permission::code).toList();
        Optional<TransactionTemplate> tx = context.getBeanProvider(PlatformTransactionManager.class).stream().findFirst().map(TransactionTemplate::new);
        List<DynamicTest> tests = new ArrayList<>();
        context.getBeansWithAnnotation(RestController.class).values().stream()
                .sorted(Comparator.comparing(b -> AopUtils.getTargetClass(b).getName()))
                .forEach(bean -> {
                    Class<?> type = AopUtils.getTargetClass(bean);
                    for (Method m : endpoints(type)) {
                        String expression = expression(type, m);
                        if (expression == null || !expression.contains("PERM_")) continue;   // isAuthenticated(), public
                        String name = type.getSimpleName() + "." + m.getName();
                        List<String> codes = codesOf(expression.strip());
                        if (codes == null) {
                            tests.add(DynamicTest.dynamicTest(name + " has a supported check", () -> {
                                throw new AssertionError(name + ": @PreAuthorize(\"" + expression + "\") is not hasAuthority('PERM_x') or "
                                        + "hasAnyAuthority('PERM_x', …); extend PermissionRules before using another form");
                            }));
                            continue;
                        }
                        String needed = String.join(" or ", codes);
                        List<String> others = all.stream().filter(c -> !codes.contains(c)).toList();
                        tests.add(DynamicTest.dynamicTest(name + " refuses a caller without " + needed, () -> {
                            Throwable t = call(bean, m, others, tx);
                            if (!(t instanceof AuthorizationDeniedException))
                                throw new AssertionError(name + " was not refused without " + needed + " (got " + describe(t) + ")");
                        }));
                        for (String code : codes) {
                            tests.add(DynamicTest.dynamicTest(name + " lets a caller with only " + code + " past the check", () -> {
                                Throwable t = call(bean, m, List.of(code), tx);
                                if (t instanceof AuthorizationDeniedException)
                                    throw new AssertionError(name + " refused a caller holding " + code);
                            }));
                        }
                    }
                });
        if (tests.isEmpty()) tests.add(DynamicTest.dynamicTest("no guarded endpoints found", () -> {
            throw new AssertionError("No @RestController endpoint with hasAuthority('PERM_x') in this context");
        }));
        return tests.stream();
    }

    /** The permission codes of a supported expression, in order; null for any other form. */
    static List<String> codesOf(String expression) {
        Matcher simple = SIMPLE.matcher(expression);
        if (simple.matches()) return List.of(simple.group(1));
        if (!ANY.matcher(expression).matches()) return null;
        List<String> codes = new ArrayList<>();
        Matcher m = PERM.matcher(expression);
        while (m.find()) codes.add(m.group(1));
        return codes;
    }

    private static List<Method> endpoints(Class<?> type) {
        List<Method> out = new ArrayList<>();
        for (Method m : type.getDeclaredMethods())
            if (!m.isSynthetic() && !Modifier.isStatic(m.getModifiers()) && AnnotatedElementUtils.hasAnnotation(m, RequestMapping.class)) out.add(m);
        out.sort(Comparator.comparing(Method::getName));
        return out;
    }

    private static String expression(Class<?> type, Method m) {
        PreAuthorize own = m.getAnnotation(PreAuthorize.class);
        if (own != null) return own.value();
        PreAuthorize onClass = type.getAnnotation(PreAuthorize.class);
        return onClass == null ? null : onClass.value();
    }

    /** Calls the endpoint through the proxy as a caller holding exactly {@code codes}; returns what it threw, or null. */
    private static Throwable call(Object bean, Method m, List<String> codes, Optional<TransactionTemplate> tx) {
        var auth = new TestingAuthenticationToken("permission-rules", null, codes.stream().map(c -> "PERM_" + c).toArray(String[]::new));
        SecurityContextHolder.getContext().setAuthentication(auth);
        try {
            m.setAccessible(true);
            Object[] args = emptyArgs(m);
            if (tx.isPresent()) {
                Throwable[] out = new Throwable[1];
                tx.get().executeWithoutResult(s -> { s.setRollbackOnly(); out[0] = invoke(bean, m, args); });
                return out[0];
            }
            return invoke(bean, m, args);
        } catch (RuntimeException e) {
            return e;
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private static Throwable invoke(Object bean, Method m, Object[] args) {
        try {
            m.invoke(bean, args);
            return null;
        } catch (InvocationTargetException e) {
            return e.getCause();
        } catch (IllegalAccessException e) {
            return e;
        } catch (RuntimeException e) {
            return e;
        }
    }

    private static final Map<Class<?>, Object> PRIMITIVE_ZERO = Map.of(
            boolean.class, false, char.class, '\0', byte.class, (byte) 0, short.class, (short) 0,
            int.class, 0, long.class, 0L, float.class, 0f, double.class, 0d);

    private static Object[] emptyArgs(Method m) {
        Class<?>[] types = m.getParameterTypes();
        Object[] args = new Object[types.length];
        for (int i = 0; i < types.length; i++) {
            Class<?> t = types[i];
            if (!t.isPrimitive()) continue;
            args[i] = PRIMITIVE_ZERO.get(t);   // a map, not a ?: chain: a chain promotes every number to double
        }
        return args;
    }

    private static String describe(Throwable t) {
        return t == null ? "a normal return" : t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage());
    }
}
