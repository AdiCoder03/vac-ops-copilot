package io.vacops.adapters.persistence;

import io.vacops.domain.AlarmEvent;
import io.vacops.domain.TelemetrySample;
import io.vacops.ports.TelemetryRepositoryPort;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class JpaTelemetryRepositoryAdapter implements TelemetryRepositoryPort {

    private final TelemetryJpaRepository telemetryRepo;
    private final AlarmJpaRepository alarmRepo;

    public JpaTelemetryRepositoryAdapter(TelemetryJpaRepository telemetryRepo, AlarmJpaRepository alarmRepo) {
        this.telemetryRepo = telemetryRepo;
        this.alarmRepo = alarmRepo;
    }

    @Override
    @Transactional
    public void saveSample(TelemetrySample sample) {
        telemetryRepo.save(new TelemetrySampleEntity(
                sample.deviceId(), sample.sector(), sample.deviceKind(),
                sample.pressureMbar(), sample.valveState(), sample.interlockTripped(), sample.timestamp()
        ));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TelemetrySample> findLatestForDevice(String deviceId) {
        return telemetryRepo.findFirstByDeviceIdOrderByRecordedAtDesc(deviceId).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TelemetrySample> findLatestPerDevice(String sector) {
        List<TelemetrySampleEntity> recent = (sector == null || sector.isBlank())
                ? telemetryRepo.findAllByOrderByRecordedAtDesc(PageRequest.of(0, 200))
                : telemetryRepo.findBySectorOrderByRecordedAtDesc(sector, PageRequest.of(0, 100));
        Map<String, TelemetrySample> latestByDevice = new LinkedHashMap<>();
        for (TelemetrySampleEntity entity : recent) {
            latestByDevice.putIfAbsent(entity.getDeviceId(), toDomain(entity));
        }
        return List.copyOf(latestByDevice.values());
    }

    @Override
    @Transactional(readOnly = true)
    public List<TelemetrySample> findRecentBySector(String sector, int limit) {
        return telemetryRepo.findBySectorOrderByRecordedAtDesc(sector, PageRequest.of(0, Math.max(1, limit)))
                .stream().map(this::toDomain).toList();
    }

    @Override
    @Transactional
    public AlarmEvent saveAlarm(AlarmEvent alarm) {
        AlarmEventEntity saved = alarmRepo.save(new AlarmEventEntity(
                alarm.deviceId(), alarm.sector(), alarm.severity().name(),
                alarm.ruleCode(), alarm.message(), alarm.acknowledged(), alarm.createdAt()
        ));
        return toDomain(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AlarmEvent> findOpenAlarms(int limit) {
        return alarmRepo.findByAcknowledgedFalseOrderByCreatedAtDesc(PageRequest.of(0, Math.max(1, limit)))
                .stream().map(this::toDomain).toList();
    }

    @Override
    @Transactional
    public boolean acknowledgeAlarm(long alarmId) {
        return alarmRepo.findById(alarmId).map(entity -> {
            entity.setAcknowledged(true);
            alarmRepo.save(entity);
            return true;
        }).orElse(false);
    }

    private TelemetrySample toDomain(TelemetrySampleEntity e) {
        return new TelemetrySample(
                e.getDeviceId(), e.getSector(), e.getDeviceKind(),
                e.getPressureMbar(), e.getValveState(), e.isInterlockTripped(), e.getRecordedAt()
        );
    }

    private AlarmEvent toDomain(AlarmEventEntity e) {
        return new AlarmEvent(
                e.getId(), e.getDeviceId(), e.getSector(),
                AlarmEvent.Severity.valueOf(e.getSeverity()),
                e.getRuleCode(), e.getMessage(), e.isAcknowledged(), e.getCreatedAt()
        );
    }
}
