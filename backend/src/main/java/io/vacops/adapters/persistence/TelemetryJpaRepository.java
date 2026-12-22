package io.vacops.adapters.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TelemetryJpaRepository extends JpaRepository<TelemetrySampleEntity, Long> {
    Optional<TelemetrySampleEntity> findFirstByDeviceIdOrderByRecordedAtDesc(String deviceId);

    List<TelemetrySampleEntity> findBySectorOrderByRecordedAtDesc(String sector, Pageable pageable);

    List<TelemetrySampleEntity> findAllByOrderByRecordedAtDesc(Pageable pageable);
}
