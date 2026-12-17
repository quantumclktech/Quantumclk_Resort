package com.quantumclk.erp.access.employee;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** GET /api/v1/admin/departments: the caller's property's active departments, for the employee form (2.2-R3 plan §3.4). */
@RestController
public class DepartmentController {

    private final AssignmentService assignments;

    DepartmentController(AssignmentService assignments) {
        this.assignments = assignments;
    }

    @GetMapping("/api/v1/admin/departments")
    @PreAuthorize("hasAuthority('PERM_employees.read')")
    List<AssignmentService.DepartmentView> list(JwtAuthenticationToken auth) {
        return assignments.departments(assignments.callerProperty(auth.getToken()));
    }
}
