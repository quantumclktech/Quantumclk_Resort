package com.quantumclk.erp.security;

import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The ERP permission catalogue (2.2-R4, D-427…D-429; SOW §22 permission controls): every permission on the Auth0 API
 * {@code erp-api}, with its module, SOW control, label and status, plus the staff menu rules. Source:
 * {@code erp/permission-catalog.json} in this library, reviewed in PRs like infra/auth0/tenant/tenant.yaml. The file is
 * validated when loaded, so a broken catalogue stops a service at start and fails its tests.
 * <p>
 * The catalogue never grants anything: access is still decided by the token's permissions and each endpoint's
 * {@code @PreAuthorize}. It names them, maps them to menus and lets the build check that endpoints, Auth0 and the
 * catalogue agree (erp-security-test {@code PermissionRules}).
 */
public final class PermissionCatalog {

    public static final String RESOURCE = "erp/permission-catalog.json";

    /** ENFORCED: an endpoint checks it; MENU: only shows a menu; RESERVED: granted in Auth0, feature not built (D-428). */
    public enum Status { ENFORCED, MENU, RESERVED }

    /** The SOW §22 permission controls. */
    public enum Control { VIEW, CREATE, EDIT, DELETE, APPROVE, EXPORT, CONFIGURE, REPORT }

    public record Permission(String code, String module, Control control, String label, String description, boolean sensitive,
                             Status status, List<String> services, String plannedIn, boolean machineOnly) { }

    /** A staff menu entry: shown when the caller holds any of {@code anyOf} and none of {@code unlessAnyOf}. */
    public record Module(String key, String label, List<String> anyOf, List<String> unlessAnyOf) {
        boolean shownFor(Set<String> held) {
            return anyOf.stream().anyMatch(held::contains) && unlessAnyOf.stream().noneMatch(held::contains);
        }
    }

    // File shape; booleans and lists are wrappers so a missing field is null, not a Jackson error.
    record RawPermission(String code, String module, String control, String label, String description, Boolean sensitive,
                         String status, List<String> services, String plannedIn, Boolean machineOnly) { }
    record RawModule(String key, String label, List<String> anyOf, List<String> unlessAnyOf) { }
    record RawFile(String about, List<RawPermission> permissions, List<RawModule> modules) { }

    private static final Pattern CODE = Pattern.compile("^[a-z]+\\.[a-z_]+$");
    private static final Pattern KEY = Pattern.compile("^[a-z]+$");
    private static volatile PermissionCatalog loaded;

    private final Map<String, Permission> permissions;
    private final List<Module> modules;

    private PermissionCatalog(Map<String, Permission> permissions, List<Module> modules) {
        this.permissions = permissions;
        this.modules = modules;
    }

    /** The catalogue shipped in this library (read once). */
    public static PermissionCatalog load() {
        PermissionCatalog c = loaded;
        if (c == null) {
            try (InputStream in = PermissionCatalog.class.getClassLoader().getResourceAsStream(RESOURCE)) {
                if (in == null) throw new IllegalStateException("Permission catalogue: " + RESOURCE + " not on the classpath");
                c = parse(in);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            loaded = c;
        }
        return c;
    }

    /** Reads and validates a catalogue; any problem is an IllegalStateException naming the bad entry. */
    public static PermissionCatalog parse(InputStream in) {
        RawFile raw;
        try {
            raw = JsonMapper.builder().build().readValue(in, RawFile.class);
        } catch (RuntimeException e) {
            throw new IllegalStateException("Permission catalogue: not valid JSON for the catalogue shape: " + e.getMessage(), e);
        }
        Map<String, Permission> byCode = new LinkedHashMap<>();
        for (RawPermission p : nonNull(raw.permissions())) {
            String code = p.code();
            if (code == null || !CODE.matcher(code).matches()) fail("code " + code + " is not module.action[_qualifier] in lower case");
            if (byCode.containsKey(code)) fail("duplicate code " + code);
            if (p.module() == null || !code.startsWith(p.module() + ".")) fail(code + ": module " + p.module() + " is not the code's prefix");
            Control control = parseEnum(Control.class, p.control(), code, "control");
            Status status = parseEnum(Status.class, p.status(), code, "status");
            if (blank(p.label()) || blank(p.description())) fail(code + ": label and description are required");
            List<String> services = List.copyOf(nonNull(p.services()));
            if (status != Status.MENU && services.isEmpty()) fail(code + ": " + status + " needs at least one service");
            if (status == Status.RESERVED && blank(p.plannedIn())) fail(code + ": RESERVED needs plannedIn (the unit that builds it)");
            byCode.put(code, new Permission(code, p.module(), control, p.label(), p.description(), Boolean.TRUE.equals(p.sensitive()),
                    status, services, p.plannedIn(), Boolean.TRUE.equals(p.machineOnly())));
        }

        List<Module> modules = new ArrayList<>();
        Set<String> keys = new HashSet<>(), usedInRules = new HashSet<>();
        for (RawModule m : nonNull(raw.modules())) {
            if (m.key() == null || !KEY.matcher(m.key()).matches()) fail("module key " + m.key() + " is not a lower-case word");
            if (!keys.add(m.key())) fail("duplicate module " + m.key());
            if (blank(m.label())) fail("module " + m.key() + ": label is required");
            List<String> anyOf = List.copyOf(nonNull(m.anyOf())), unless = List.copyOf(nonNull(m.unlessAnyOf()));
            if (anyOf.isEmpty()) fail("module " + m.key() + ": anyOf needs at least one permission");
            for (String code : concat(anyOf, unless)) {
                if (!byCode.containsKey(code)) fail("module " + m.key() + ": unknown permission " + code);
                usedInRules.add(code);
            }
            modules.add(new Module(m.key(), m.label(), anyOf, unless));
        }
        byCode.values().stream().filter(p -> p.status() == Status.MENU && !usedInRules.contains(p.code())).findFirst()
                .ifPresent(p -> fail(p.code() + ": MENU but no module rule uses it"));
        return new PermissionCatalog(Map.copyOf(byCode), List.copyOf(modules));
    }

    public Optional<Permission> find(String code) {
        return Optional.ofNullable(permissions.get(code));
    }

    /** Every permission, sorted by code. */
    public List<Permission> all() {
        return permissions.values().stream().sorted(java.util.Comparator.comparing(Permission::code)).toList();
    }

    public List<Module> modules() {
        return modules;
    }

    /** Menu module keys for a caller's permissions, in menu order (D-429). Cosmetic: the backend checks every request. */
    public List<String> modulesFor(Collection<String> held) {
        Set<String> set = Set.copyOf(held);
        return modules.stream().filter(m -> m.shownFor(set)).map(Module::key).toList();
    }

    /** ENFORCED permission codes a service must check on at least one endpoint (D-428). */
    public List<String> enforcedBy(String service) {
        return permissions.values().stream().filter(p -> p.status() == Status.ENFORCED && p.services().contains(service))
                .map(Permission::code).sorted().toList();
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> type, String value, String code, String field) {
        try {
            return Enum.valueOf(type, String.valueOf(value));
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Permission catalogue: " + code + ": unknown " + field + " " + value);
        }
    }

    private static <T> List<T> nonNull(List<T> list) {
        return list == null ? List.of() : list;
    }

    private static List<String> concat(List<String> a, List<String> b) {
        List<String> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static void fail(String message) {
        throw new IllegalStateException("Permission catalogue: " + message);
    }
}
