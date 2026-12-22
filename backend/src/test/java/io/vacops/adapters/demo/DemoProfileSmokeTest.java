package io.vacops.adapters.demo;

import static org.assertj.core.api.Assertions.assertThat;

import io.vacops.adapters.kafka.KafkaTelemetryConsumer;
import io.vacops.domain.TelemetrySample;
import io.vacops.ports.TelemetryRepositoryPort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/** Boots the real {@code demo} profile (H2, no Kafka, no Flyway) and checks the startup seed landed in the DB. */
@SpringBootTest
@ActiveProfiles("demo")
@DirtiesContext
class DemoProfileSmokeTest {

    @Autowired
    private ApplicationContext context;

    @Autowired
    private TelemetryRepositoryPort repository;

    @Test
    void demoProfileBootsWithoutKafkaAndSeedsTwelveDevicesAcrossFourSectors() {
        assertThat(context.getBeanNamesForType(DemoTelemetrySeeder.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(KafkaTelemetryConsumer.class)).isEmpty();

        assertThat(repository.findLatestPerDevice(null)).hasSize(12)
                .extracting(TelemetrySample::sector)
                .containsOnly("SEC-12", "SEC-34", "SEC-56", "SEC-78");
    }
}
