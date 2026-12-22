package io.vacops.adapters.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import io.vacops.domain.AlarmEvaluator;
import io.vacops.domain.AlarmEvent;
import io.vacops.domain.TelemetrySample;
import io.vacops.ports.TelemetryRepositoryPort;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DemoTelemetrySeederTest {

    private InMemoryTelemetryRepository repository;
    private DemoTelemetrySeeder seeder;

    @BeforeEach
    void setUp() {
        repository = new InMemoryTelemetryRepository();
        seeder = new DemoTelemetrySeeder(
                repository, new AlarmEvaluator(), new SteppingClock(Instant.parse("2026-12-22T12:00:00Z")), new Random(42));
    }

    @Test
    void startupSeedPopulatesAllFourSectorsWithTwelveHealthyDevices() {
        seeder.seedOnStartup();

        assertThat(repository.samples).hasSize(12);
        assertThat(repository.samples).extracting(TelemetrySample::deviceId).doesNotHaveDuplicates();
        assertThat(repository.samples).extracting(TelemetrySample::sector)
                .containsOnly("SEC-12", "SEC-34", "SEC-56", "SEC-78");
        for (String sector : DemoTelemetrySeeder.sectors()) {
            assertThat(repository.findLatestPerDevice(sector))
                    .extracting(TelemetrySample::deviceKind)
                    .containsExactlyInAnyOrder("PENNING_GAUGE", "ION_PUMP", "SECTOR_VALVE");
        }
        assertThat(repository.samples).allSatisfy(sample -> {
            assertThat(sample.pressureMbar()).isBetween(1.0e-10, 1.0e-9);
            assertThat(sample.interlockTripped()).isFalse();
        });
        assertThat(repository.samples)
                .filteredOn(sample -> sample.deviceKind().equals("SECTOR_VALVE"))
                .extracting(TelemetrySample::valveState)
                .containsOnly("OPEN");
        assertThat(repository.alarms).isEmpty();
    }

    @Test
    void injectedLeakTripsInterlockAndRaisesCriticalPressureAlarmOnlyInLeakingSector() {
        seeder.seedOnStartup();

        seeder.injectLeak("SEC-34", 6);
        tick(6);

        assertThat(repository.alarms).extracting(AlarmEvent::sector).containsOnly("SEC-34");
        assertThat(repository.alarms)
                .filteredOn(alarm -> alarm.deviceId().equals("VGP-34A"))
                .extracting(AlarmEvent::ruleCode)
                .contains("CRIT_UHV_PRESSURE", "RAPID_PRESSURE_RISE");
        assertThat(repository.alarms).extracting(AlarmEvent::ruleCode).doesNotContain("INTERLOCK_MISMATCH");

        TelemetrySample valve = repository.findLatestForDevice("VVS-34").orElseThrow();
        assertThat(valve.interlockTripped()).isTrue();
        assertThat(valve.valveState()).isEqualTo("CLOSED");
        assertThat(repository.findLatestForDevice("VVS-12").orElseThrow().valveState()).isEqualTo("OPEN");
    }

    @Test
    void sectorRecoversToBaselineAndValveReopensAfterLeakEnds() {
        // Run through the built-in periodic leak (a manual injection here would overlap with it)
        tick(DemoTelemetrySeeder.LEAK_START_TICK + DemoTelemetrySeeder.LEAK_DURATION_TICKS - 1);
        assertThat(repository.findLatestForDevice("VVS-34").orElseThrow().valveState()).isEqualTo("CLOSED");

        tick(15);

        TelemetrySample gauge = repository.findLatestForDevice("VGP-34A").orElseThrow();
        assertThat(gauge.pressureMbar()).isLessThan(AlarmEvaluator.WARN_PRESSURE_MBAR);
        assertThat(gauge.interlockTripped()).isFalse();
        assertThat(repository.findLatestForDevice("VVS-34").orElseThrow().valveState()).isEqualTo("OPEN");

        int alarmsAfterRecovery = repository.alarms.size();
        tick(1);
        assertThat(repository.alarms).hasSize(alarmsAfterRecovery);
    }

    @Test
    void periodicLeakFiresWithoutManualInjectionAndIsOverBeforeTheNextCycle() {
        tick(DemoTelemetrySeeder.LEAK_START_TICK - 1);
        assertThat(repository.alarms).isEmpty();

        tick(DemoTelemetrySeeder.LEAK_PERIOD_TICKS - DemoTelemetrySeeder.LEAK_START_TICK + 1);

        assertThat(repository.alarms).extracting(AlarmEvent::ruleCode).contains("CRIT_UHV_PRESSURE");
        assertThat(repository.alarms).extracting(AlarmEvent::sector).containsOnly("SEC-34");
        assertThat(repository.findLatestForDevice("VGP-34A").orElseThrow().pressureMbar())
                .isLessThan(AlarmEvaluator.WARN_PRESSURE_MBAR);
    }

    @Test
    void rejectsLeakInjectionForUnknownSector() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> seeder.injectLeak("SEC-99", 3))
                .withMessageContaining("SEC-99");
    }

    private void tick(int times) {
        for (int i = 0; i < times; i++) {
            seeder.tick();
        }
    }

    /** Advances 3 s on every read so consecutive ticks have a realistic dt for rate-of-rise evaluation. */
    private static final class SteppingClock extends Clock {
        private Instant now;

        SteppingClock(Instant start) {
            this.now = start;
        }

        @Override
        public Instant instant() {
            Instant current = now;
            now = now.plus(Duration.ofSeconds(3));
            return current;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    private static final class InMemoryTelemetryRepository implements TelemetryRepositoryPort {
        final List<TelemetrySample> samples = new ArrayList<>();
        final List<AlarmEvent> alarms = new ArrayList<>();
        private final Map<String, TelemetrySample> latestByDevice = new LinkedHashMap<>();

        @Override
        public void saveSample(TelemetrySample sample) {
            samples.add(sample);
            latestByDevice.put(sample.deviceId(), sample);
        }

        @Override
        public Optional<TelemetrySample> findLatestForDevice(String deviceId) {
            return Optional.ofNullable(latestByDevice.get(deviceId));
        }

        @Override
        public List<TelemetrySample> findLatestPerDevice(String sector) {
            return latestByDevice.values().stream()
                    .filter(sample -> sector == null || sample.sector().equals(sector))
                    .toList();
        }

        @Override
        public List<TelemetrySample> findRecentBySector(String sector, int limit) {
            return samples.reversed().stream()
                    .filter(sample -> sample.sector().equals(sector))
                    .limit(limit)
                    .toList();
        }

        @Override
        public AlarmEvent saveAlarm(AlarmEvent alarm) {
            alarms.add(alarm);
            return alarm;
        }

        @Override
        public List<AlarmEvent> findOpenAlarms(int limit) {
            return alarms.reversed().stream().filter(alarm -> !alarm.acknowledged()).limit(limit).toList();
        }

        @Override
        public boolean acknowledgeAlarm(long alarmId) {
            return false;
        }
    }
}
