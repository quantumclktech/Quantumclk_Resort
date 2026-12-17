package com.quantumclk.erp.access.employee;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * What the API returns about an employee. No identity-provider internals beyond the link flag. property and departments
 * (primary first) come from access_db assignments (2.2-R3); null when not loaded.
 */
public record EmployeeView(UUID id, String firstName, String lastName, String email, String username, String mobile,
                           String jobRole, boolean whatsappOptIn, String status, String statusReason,
                           boolean identityLinked, Instant createdAt, Instant updatedAt, int version, String panMasked,
                           String property, List<String> departments) {
    public static EmployeeView of(Employee e) {
        return new EmployeeView(e.getId(), e.getFirstName(), e.getLastName(), e.getEmail(), e.getUsername(), e.getMobileE164(),
                e.getJobRole(), e.isWhatsappOptIn(), e.getStatus(), e.getStatusReason(), e.getIdpSubject() != null,
                e.getCreatedAt(), e.getUpdatedAt(), e.getVersion(), e.getPanMasked(), null, null);
    }

    public EmployeeView withScope(AssignmentService.EmployeeScope s) {
        return new EmployeeView(id, firstName, lastName, email, username, mobile, jobRole, whatsappOptIn, status, statusReason,
                identityLinked, createdAt, updatedAt, version, panMasked, s.property(), s.departments());
    }
}
