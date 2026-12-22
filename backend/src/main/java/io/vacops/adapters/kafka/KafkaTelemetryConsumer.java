package io.vacops.adapters.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.vacops.domain.AlarmEvaluator;
import io.vacops.domain.AlarmEvent;
import io.vacops.domain.TelemetrySample;
import io.vacops.ports.TelemetryRepositoryPort;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "vacops.kafka.enabled", havingValue = "true", matchIfMissing = true)
public class KafkaTelemetryConsumer {

    private static final Logger log = LoggerFactory.getLogger(KafkaTelemetryConsumer.class);

    private final ObjectMapper objectMapper;
    private final TelemetryRepositoryPort repository;
    private final AlarmEvaluator alarmEvaluator;

    public KafkaTelemetryConsumer(
            ObjectMapper objectMapper,
            TelemetryRepositoryPort repository,
            AlarmEvaluator alarmEvaluator
    ) {
        this.objectMapper = objectMapper;
        this.repository = repository;
        this.alarmEvaluator = alarmEvaluator;
    }

    @KafkaListener(topics = "${vacops.kafka.topic:vacuum.telemetry}", groupId = "${spring.kafka.consumer.group-id:vac-ops-backend}")
    public void consume(String payload) {
        try {
            TelemetrySample sample = objectMapper.readValue(payload, TelemetrySample.class);
            TelemetrySample previous = repository.findLatestForDevice(sample.deviceId()).orElse(null);
            repository.saveSample(sample);
            List<AlarmEvent> alarms = alarmEvaluator.evaluate(sample, previous);
            for (AlarmEvent alarm : alarms) {
                repository.saveAlarm(alarm);
            }
        } catch (Exception ex) {
            log.warn("Rejected malformed telemetry message on Kafka topic: {}", ex.getMessage());
        }
    }
}
