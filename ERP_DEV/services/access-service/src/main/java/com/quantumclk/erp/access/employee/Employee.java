package com.quantumclk.erp.access.employee;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.UUID;

/** ERP-side employee profile (AUTHENTICATION.md §9). Authorization never reads jobRole; it reads the token. */
@Entity
@Table(name = "employee")
public class Employee {
    @Id private UUID id;
    /** Identity-provider subject (Auth0 "auth0|…", 2.0-I4). (The old keycloak_user_id column was dropped in V7, 2.0-I8.) */
    @Column(name = "idp_subject") private String idpSubject;
    @Column(name = "first_name") private String firstName;
    @Column(name = "last_name") private String lastName;
    private String email;
    private String username;
    @Column(name = "mobile_e164") private String mobileE164;
    @Column(name = "job_role") private String jobRole;
    @Column(name = "whatsapp_opt_in") private boolean whatsappOptIn;
    /** Masked PAN only (XXXXXX234F) plus its keyed hash; the full PAN is never stored (D-139). */
    @Column(name = "pan_masked") private String panMasked;
    @Column(name = "pan_hash") private String panHash;
    private String status;
    @Column(name = "status_reason") private String statusReason;
    @Column(name = "invite_sent_at") private Instant inviteSentAt;
    /** Last assignment change and last successful push of the scope to Auth0 (V8, 2.2-R3 plan §3.2). */
    @Column(name = "scope_changed_at") private Instant scopeChangedAt;
    @Column(name = "scope_synced_at") private Instant scopeSyncedAt;
    @Column(name = "created_by") private UUID createdBy;
    @Column(name = "updated_by") private UUID updatedBy;
    @Column(name = "created_at") private Instant createdAt;
    @Column(name = "updated_at") private Instant updatedAt;
    @Version private int version;

    protected Employee() { }

    public Employee(UUID id, String firstName, String lastName, String email, String username, String mobileE164,
                    String jobRole, boolean whatsappOptIn, String panMasked, String panHash, UUID actor, Instant now) {
        this.panMasked = panMasked; this.panHash = panHash;
        this.id = id; this.firstName = firstName; this.lastName = lastName; this.email = email; this.username = username;
        this.mobileE164 = mobileE164; this.jobRole = jobRole; this.whatsappOptIn = whatsappOptIn;
        this.status = "PENDING_PROVISIONING"; this.createdBy = actor; this.updatedBy = actor; this.createdAt = now; this.updatedAt = now;
    }

    public void linkIdentity(String idpSubject) { this.idpSubject = idpSubject; }

    public void setJobRole(String jobRole, UUID actor, Instant now) {
        this.jobRole = jobRole; this.updatedBy = actor; this.updatedAt = now;
    }

    public void setStatus(String status, String reason, UUID actor, Instant now) {
        this.status = status; this.statusReason = reason; this.updatedBy = actor; this.updatedAt = now;
    }

    /** Edit (D-391): name, mobile, WhatsApp opt-in, PAN. Email, username and role are changed elsewhere or not at all. */
    public void edit(String firstName, String lastName, String mobileE164, boolean whatsappOptIn, String panMasked, String panHash,
                     UUID actor, Instant now) {
        this.firstName = firstName; this.lastName = lastName; this.mobileE164 = mobileE164; this.whatsappOptIn = whatsappOptIn;
        this.panMasked = panMasked; this.panHash = panHash; this.updatedBy = actor; this.updatedAt = now;
    }

    /** A new set-password link went out; it expires 72 h from now (D-393). */
    public void inviteSent(Instant now) { this.inviteSentAt = now; }

    /** Departments changed (2.2-R3): the scope must be pushed to Auth0 again. */
    public void scopeChanged(UUID actor, Instant now) { this.scopeChangedAt = now; this.updatedBy = actor; this.updatedAt = now; }

    /** Auth0 holds the scope as of {@code now}. */
    public void scopeSynced(Instant now) { this.scopeSyncedAt = now; }

    /** True when Auth0 may hold an older scope than access_db. */
    public boolean scopeNeedsSync() { return scopeChangedAt != null && (scopeSyncedAt == null || scopeSyncedAt.isBefore(scopeChangedAt)); }

    public Instant getInviteSentAt() { return inviteSentAt; }
    public Instant getScopeChangedAt() { return scopeChangedAt; }
    public Instant getScopeSyncedAt() { return scopeSyncedAt; }
    String getPanHash() { return panHash; }
    public UUID getId() { return id; }
    public String getIdpSubject() { return idpSubject; }
    public String getFirstName() { return firstName; }
    public String getLastName() { return lastName; }
    public String getEmail() { return email; }
    public String getUsername() { return username; }
    public String getJobRole() { return jobRole; }
    public String getStatus() { return status; }
    public String getStatusReason() { return statusReason; }
    public String getMobileE164() { return mobileE164; }
    public boolean isWhatsappOptIn() { return whatsappOptIn; }
    public String getPanMasked() { return panMasked; }
    public UUID getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public int getVersion() { return version; }
}
