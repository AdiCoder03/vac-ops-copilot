package io.vacops.adapters.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "telemetry_samples")
public class TelemetrySampleEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_id", nullable = false)
    private String deviceId;

    @Column(nullable = false)
    private String sector;

    @Column(name = "device_kind", nullable = false)
    private String deviceKind;

    @Column(name = "pressure_mbar", nullable = false)
    private double pressureMbar;

    @Column(name = "valve_state", nullable = false)
    private String valveState;

    @Column(name = "interlock_tripped", nullable = false)
    private boolean interlockTripped;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    public TelemetrySampleEntity() {}

    public TelemetrySampleEntity(String deviceId, String sector, String deviceKind,
                                 double pressureMbar, String valveState, boolean interlockTripped, Instant recordedAt) {
        this.deviceId = deviceId;
        this.sector = sector;
        this.deviceKind = deviceKind;
        this.pressureMbar = pressureMbar;
        this.valveState = valveState;
        this.interlockTripped = interlockTripped;
        this.recordedAt = recordedAt;
    }

    public Long getId() { return id; }
    public String getDeviceId() { return deviceId; }
    public String getSector() { return sector; }
    public String getDeviceKind() { return deviceKind; }
    public double getPressureMbar() { return pressureMbar; }
    public String getValveState() { return valveState; }
    public boolean isInterlockTripped() { return interlockTripped; }
    public Instant getRecordedAt() { return recordedAt; }
}
