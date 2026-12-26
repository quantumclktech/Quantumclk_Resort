package com.quantumclk.erp.access.employee;

import com.quantumclk.erp.security.PermissionCatalog;
import com.quantumclk.erp.security.RoleBundles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * GET /api/v1/admin/permissions (2.2-R6a plan §3.5, D-446): every staff permission in the catalogue with the roles that
 * bundle it and the count of ACTIVE temporary grants (2.2-R6b), for the read-only Permissions screen. Machine-only permissions are left out (no person holds them).
 */
@RestController
public class PermissionsController {

    public record PermissionView(String code, String module, String control, String label, String description, boolean sensitive,
                                 String status, List<String> holders, int temporaryHolders) { }

    private final List<PermissionView> views;
    private final JdbcTemplate jdbc;

    PermissionsController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        PermissionCatalog catalog = PermissionCatalog.load();
        RoleBundles bundles = RoleBundles.load();
        this.views = catalog.all().stream().filter(p -> !p.machineOnly())
                .map(p -> new PermissionView(p.code(), p.module(), p.control().name(), p.label(), p.description(), p.sensitive(),
                        p.status().name(), bundles.holders(p.code()), 0))
                .toList();
    }

    @GetMapping("/api/v1/admin/permissions")
    @PreAuthorize("hasAuthority('PERM_roles.assign')")
    List<PermissionView> list() {
        // temporaryHolders (2.2-R6b plan §3.8): how many people hold the permission through an ACTIVE temporary grant.
        Map<String, Integer> temporary = new HashMap<>();
        jdbc.query("SELECT permission, count(*) FROM temporary_grant WHERE status = 'ACTIVE' GROUP BY permission",
                rs -> { temporary.put(rs.getString(1), rs.getInt(2)); });
        return views.stream().map(v -> new PermissionView(v.code(), v.module(), v.control(), v.label(), v.description(), v.sensitive(),
                v.status(), v.holders(), temporary.getOrDefault(v.code(), 0))).toList();
    }
}
