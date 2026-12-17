package com.quantumclk.erp.access.assignment;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface EmployeeAssignmentRepository extends JpaRepository<EmployeeAssignment, UUID> {
    /** Primary first, then by assignment time. */
    List<EmployeeAssignment> findByEmployeeIdOrderByPrimaryDescAssignedAt(UUID employeeId);
}
