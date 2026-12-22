package io.vacops.adapters.persistence;

import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AlarmJpaRepository extends JpaRepository<AlarmEventEntity, Long> {
    List<AlarmEventEntity> findByAcknowledgedFalseOrderByCreatedAtDesc(Pageable pageable);
}
