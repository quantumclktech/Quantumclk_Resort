package com.quantumclk.erp.access.assignment;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DepartmentRepository extends JpaRepository<Department, UUID> {
    Optional<Department> findByPropertyIdAndCode(UUID propertyId, String code);

    List<Department> findByPropertyIdAndStatusOrderByName(UUID propertyId, String status);
}
