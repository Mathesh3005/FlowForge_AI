package com.flowforge.backend.audit.entity;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Entity
@Immutable
@Table(name = "audit_logs")
public class AuditEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "actor_user_id", updatable = false)
    private UUID actorUserId;

    @Column(name = "actor_membership_id", updatable = false)
    private UUID actorMembershipId;

    @Column(name = "actor_type", nullable = false, updatable = false, length = 20)
    private String actorType;

    @Column(name = "action", nullable = false, updatable = false, length = 120)
    private String eventType;

    @Column(name = "resource_type", nullable = false, updatable = false, length = 80)
    private String targetType;

    @Column(name = "resource_id", updatable = false)
    private UUID targetId;

    @Column(name = "correlation_id", updatable = false)
    private UUID correlationId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metadata", nullable = false, updatable = false, columnDefinition = "jsonb")
    private Map<String, Object> metadata;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    protected AuditEvent() {
    }

    public AuditEvent(UUID tenantId, UUID actorUserId, UUID actorMembershipId, String actorType, String eventType,
                      String targetType, UUID targetId, UUID correlationId, Map<String, Object> metadata,
                      Instant occurredAt) {
        this.tenantId = tenantId;
        this.actorUserId = actorUserId;
        this.actorMembershipId = actorMembershipId;
        this.actorType = actorType;
        this.eventType = eventType;
        this.targetType = targetType;
        this.targetId = targetId;
        this.correlationId = correlationId;
        this.metadata = Map.copyOf(metadata);
        this.occurredAt = occurredAt;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getActorUserId() { return actorUserId; }
    public UUID getActorMembershipId() { return actorMembershipId; }
    public String getActorType() { return actorType; }
    public String getEventType() { return eventType; }
    public String getTargetType() { return targetType; }
    public UUID getTargetId() { return targetId; }
    public UUID getCorrelationId() { return correlationId; }
    public Map<String, Object> getMetadata() { return metadata; }
    public Instant getOccurredAt() { return occurredAt; }
}