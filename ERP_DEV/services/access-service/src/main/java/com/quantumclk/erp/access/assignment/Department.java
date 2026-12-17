package com.quantumclk.erp.access.assignment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * A department of a property. The codes are what tokens carry ({@code https://goldenhills/departments}); seeded as
 * placeholders until the client answers Q-053 (D-423).
 */
@Entity
@Table(name = "department")
public class Department {
    @Id private UUID id;
    @Column(name = "property_id") private UUID propertyId;
    private String code;
    private String name;
    private String status;
    @Column(name = "created_at") private Instant createdAt;

    protected Department() { }

    public UUID getId() { return id; }
    public UUID getPropertyId() { return propertyId; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getStatus() { return status; }
    public boolean isActive() { return "ACTIVE".equals(status); }
    public Instant getCreatedAt() { return createdAt; }
}
