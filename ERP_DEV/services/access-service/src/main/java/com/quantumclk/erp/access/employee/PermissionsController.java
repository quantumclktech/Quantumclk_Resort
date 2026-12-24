package com.quantumclk.erp.access.employee;

import com.quantumclk.erp.security.PermissionCatalog;
import com.quantumclk.erp.security.RoleBundles;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * GET /api/v1/admin/permissions (2.2-R6a plan §3.5, D-446): every staff permission in the catalogue with the roles that
 * bundle it, for the read-only Permissions screen. Machine-only permissions are left out (no person holds them).
 */
@RestController
public class PermissionsController {

    public record PermissionView(String code, String module, String control, String label, String description, boolean sensitive,
                                 String status, List<String> holders) { }

    private final List<PermissionView> views;

    PermissionsController() {
        PermissionCatalog catalog = PermissionCatalog.load();
        RoleBundles bundles = RoleBundles.load();
        this.views = catalog.all().stream().filter(p -> !p.machineOnly())
                .map(p -> new PermissionView(p.code(), p.module(), p.control().name(), p.label(), p.description(), p.sensitive(),
                        p.status().name(), bundles.holders(p.code())))
                .toList();
    }

    @GetMapping("/api/v1/admin/permissions")
    @PreAuthorize("hasAuthority('PERM_roles.assign')")
    List<PermissionView> list() {
        return views;
    }
}
