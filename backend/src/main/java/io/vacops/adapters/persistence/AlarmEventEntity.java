package io.vacops.adapters.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "alarm_events")
public class AlarmEventEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_id", nullable = false)
    private String deviceId;

    @Column(nullable = false)
    private String sector;

    @Column(nullable = false)
    private String severity;

    @Column(name = "rule_code", nullable = false)
    private String ruleCode;

    @Column(nullable = false)
    private String message;

    @Column(nullable = false)
    private boolean acknowledged;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public AlarmEventEntity() {}

    public AlarmEventEntity(String deviceId, String sector, String severity, String ruleCode,
                            String message, boolean acknowledged, Instant createdAt) {
        this.deviceId = deviceId;
        this.sector = sector;
        this.severity = severity;
        this.ruleCode = ruleCode;
        this.message = message;
        this.acknowledged = acknowledged;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public String getDeviceId() { return deviceId; }
    public String getSector() { return sector; }
    public String getSeverity() { return severity; }
    public String getRuleCode() { return ruleCode; }
    public String getMessage() { return message; }
    public boolean isAcknowledged() { return acknowledged; }
    public void setAcknowledged(boolean acknowledged) { this.acknowledged = acknowledged; }
    public Instant getCreatedAt() { return createdAt; }
}
