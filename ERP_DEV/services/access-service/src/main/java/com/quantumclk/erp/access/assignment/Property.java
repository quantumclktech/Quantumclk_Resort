package com.quantumclk.erp.access.assignment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** A resort. One row today (GHR, seeded by V8, D-149); rows are never deleted, only made INACTIVE. */
@Entity
@Table(name = "property")
public class Property {
    /** The property seeded by V8; fixed so tests and seeds can name it. */
    public static final UUID GHR_ID = UUID.fromString("00000000-0000-4000-8000-000000000001");
    public static final String GHR = "GHR";

    @Id private UUID id;
    private String code;
    private String name;
    private String status;
    @Column(name = "created_at") private Instant createdAt;

    protected Property() { }

    public UUID getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getStatus() { return status; }
    public boolean isActive() { return "ACTIVE".equals(status); }
    public Instant getCreatedAt() { return createdAt; }
}
