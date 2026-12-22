package io.vacops.ports;

import io.vacops.domain.AlarmEvent;
import io.vacops.domain.TelemetrySample;
import java.util.List;
import java.util.Optional;

public interface TelemetryRepositoryPort {
    void saveSample(TelemetrySample sample);

    Optional<TelemetrySample> findLatestForDevice(String deviceId);

    List<TelemetrySample> findLatestPerDevice(String sector);

    List<TelemetrySample> findRecentBySector(String sector, int limit);

    AlarmEvent saveAlarm(AlarmEvent alarm);

    List<AlarmEvent> findOpenAlarms(int limit);

    boolean acknowledgeAlarm(long alarmId);
}
