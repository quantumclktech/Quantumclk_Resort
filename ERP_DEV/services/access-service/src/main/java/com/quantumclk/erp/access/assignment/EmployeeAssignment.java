package com.quantumclk.erp.access.assignment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * One department an employee works in. At most one primary per employee and the department must belong to the
 * assignment's property: both enforced by the database (V8).
 */
@Entity
@Table(name = "employee_assignment")
public class EmployeeAssignment {
    @Id private UUID id;
    @Column(name = "employee_id") private UUID employeeId;
    @Column(name = "property_id") private UUID propertyId;
    @Column(name = "department_id") private UUID departmentId;
    @Column(name = "is_primary") private boolean primary;
    /** Null only for SYSTEM_* actors (the V8 backfill). */
    @Column(name = "assigned_by") private UUID assignedBy;
    @Column(name = "assigned_at") private Instant assignedAt;

    protected EmployeeAssignment() { }

    public EmployeeAssignment(UUID id, UUID employeeId, Department department, boolean primary, UUID assignedBy, Instant assignedAt) {
        this.id = id; this.employeeId = employeeId; this.propertyId = department.getPropertyId();
        this.departmentId = department.getId(); this.primary = primary; this.assignedBy = assignedBy; this.assignedAt = assignedAt;
    }

    public UUID getId() { return id; }
    public UUID getEmployeeId() { return employeeId; }
    public UUID getPropertyId() { return propertyId; }
    public UUID getDepartmentId() { return departmentId; }
    public boolean isPrimary() { return primary; }
    public UUID getAssignedBy() { return assignedBy; }
    public Instant getAssignedAt() { return assignedAt; }
}
