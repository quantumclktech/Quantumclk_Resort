package com.quantumclk.erp.security;

import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The staff roles and the erp-api permissions each one bundles (2.2-R6a, D-446). Auth0 holds the real bundles
 * (infra/auth0/tenant/tenant.yaml); this copy, {@code erp/role-bundles.json}, is checked equal to it by
 * infra/auth0 {@code test/catalogue.test.mjs}. Services use it to tell which roles are <em>sensitive</em> (hold a
 * sensitive catalogue permission, D-440: giving one needs four-eyes approval, D-224) and to show who holds what.
 * <p>
 * Like the catalogue it grants nothing: access is still decided by the token's permissions.
 */
public final class RoleBundles {

    public static final String RESOURCE = "erp/role-bundles.json";
    private static final Pattern ROLE = Pattern.compile("[A-Z][A-Z_]*");
    private static volatile RoleBundles loaded;

    record RawRole(String name, List<String> permissions) { }
    record RawFile(String about, List<RawRole> roles) { }

    private final Map<String, Set<String>> byRole;

    private RoleBundles(Map<String, Set<String>> byRole) {
        this.byRole = byRole;
    }

    /** The bundles shipped in this library (read once). */
    public static RoleBundles load() {
        RoleBundles b = loaded;
        if (b == null) {
            try (InputStream in = RoleBundles.class.getClassLoader().getResourceAsStream(RESOURCE)) {
                if (in == null) throw new IllegalStateException("Role bundles: " + RESOURCE + " not on the classpath");
                b = parse(in);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            loaded = b;
        }
        return b;
    }

    /** Reads and validates a bundles file; any problem is an IllegalStateException naming the bad entry. */
    public static RoleBundles parse(InputStream in) {
        RawFile raw;
        try {
            raw = JsonMapper.builder().build().readValue(in, RawFile.class);
        } catch (RuntimeException e) {
            throw new IllegalStateException("Role bundles: not valid JSON for the bundles shape: " + e.getMessage(), e);
        }
        Map<String, Set<String>> byRole = new LinkedHashMap<>();
        for (RawRole r : raw.roles() == null ? List.<RawRole>of() : raw.roles()) {
            if (r.name() == null || !ROLE.matcher(r.name()).matches())
                throw new IllegalStateException("Role bundles: role name " + r.name() + " is not UPPER_CASE");
            if (byRole.containsKey(r.name())) throw new IllegalStateException("Role bundles: duplicate role " + r.name());
            Set<String> perms = new LinkedHashSet<>();
            for (String p : r.permissions() == null ? List.<String>of() : r.permissions()) {
                if (!perms.add(p)) throw new IllegalStateException("Role bundles: role " + r.name() + " lists " + p + " twice");
            }
            byRole.put(r.name(), Set.copyOf(perms));
        }
        return new RoleBundles(byRole);
    }

    /** Role names, in file order (the order of tenant.yaml). */
    public List<String> roles() {
        return List.copyOf(byRole.keySet());
    }

    /** The permissions a role bundles; empty for a role that does not exist (yet). */
    public Set<String> permissionsOf(String role) {
        return byRole.getOrDefault(role, Set.of());
    }

    /** Roles bundling the permission, in file order. */
    public List<String> holders(String permission) {
        return byRole.entrySet().stream().filter(e -> e.getValue().contains(permission)).map(Map.Entry::getKey).toList();
    }

    /** A role is sensitive when it bundles any permission the catalogue marks sensitive (D-440). */
    public boolean isSensitive(String role, PermissionCatalog catalog) {
        return permissionsOf(role).stream().anyMatch(p -> catalog.find(p).map(PermissionCatalog.Permission::sensitive).orElse(false));
    }

    /** The sensitive roles, in file order. */
    public List<String> sensitiveRoles(PermissionCatalog catalog) {
        return roles().stream().filter(r -> isSensitive(r, catalog)).toList();
    }

    /** Every bundled permission that is not a catalogue code or is machine-only (empty when the file is sound). */
    public List<String> problems(PermissionCatalog catalog) {
        List<String> out = new ArrayList<>();
        for (var e : byRole.entrySet()) {
            for (String p : e.getValue().stream().sorted().toList()) {
                var found = catalog.find(p);
                if (found.isEmpty()) out.add("role " + e.getKey() + " holds " + p + ", which is not in the catalogue");
                else if (found.get().machineOnly()) out.add("role " + e.getKey() + " holds " + p + ", which is machine-only");
            }
        }
        return out;
    }
}
