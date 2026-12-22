package io.vacops.adapters.demo;

import io.vacops.domain.AlarmEvaluator;
import io.vacops.domain.TelemetrySample;
import io.vacops.ports.TelemetryRepositoryPort;
import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.random.RandomGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * In-process stand-in for the Python simulator + Kafka pipeline, active only under the {@code demo} profile.
 * Feeds simulated readings for four UHV sectors through the same save-then-evaluate path as
 * {@code KafkaTelemetryConsumer}, including a periodic transient leak in SEC-34 that trips the
 * sector interlock (valve CLOSED) and then pumps back down to baseline.
 */
@Component
@EnableScheduling
@ConditionalOnProperty(name = "vacops.demo.enabled", havingValue = "true")
public class DemoTelemetrySeeder {

    static final String LEAK_SECTOR = "SEC-34";
    static final int LEAK_PERIOD_TICKS = 40;
    static final int LEAK_START_TICK = 10;
    static final int LEAK_DURATION_TICKS = 6;

    private static final Logger log = LoggerFactory.getLogger(DemoTelemetrySeeder.class);

    private static final double INTERLOCK_SETPOINT_MBAR = AlarmEvaluator.CRIT_PRESSURE_MBAR;
    private static final double LEAK_GROWTH_FACTOR = 3.8;
    private static final double LEAK_INFLUX_MBAR = 4.0e-8;
    private static final double LEAK_CEILING_MBAR = 5.0e-5;
    private static final double PUMP_DOWN_FACTOR = 0.35;
    private static final double JITTER_LOG_SPAN = 0.08;
    private static final double ION_PUMP_READBACK_RATIO = 1.05;

    /** Nominal UHV baseline per sector, in mbar. */
    private static final Map<String, Double> BASELINE_MBAR = baselines();

    private final TelemetryRepositoryPort repository;
    private final AlarmEvaluator alarmEvaluator;
    private final Clock clock;
    private final RandomGenerator random;

    private final Map<String, Double> sectorPressureMbar = new LinkedHashMap<>(BASELINE_MBAR);
    private long tickCount;
    private String leakSector;
    private int leakTicksRemaining;

    @Autowired
    public DemoTelemetrySeeder(TelemetryRepositoryPort repository, AlarmEvaluator alarmEvaluator) {
        this(repository, alarmEvaluator, Clock.systemUTC(), new Random());
    }

    DemoTelemetrySeeder(
            TelemetryRepositoryPort repository,
            AlarmEvaluator alarmEvaluator,
            Clock clock,
            RandomGenerator random
    ) {
        this.repository = repository;
        this.alarmEvaluator = alarmEvaluator;
        this.clock = clock;
        this.random = random;
    }

    static List<String> sectors() {
        return List.copyOf(BASELINE_MBAR.keySet());
    }

    @EventListener(ApplicationReadyEvent.class)
    public void seedOnStartup() {
        tick();
        log.info("Demo profile active: seeded {} sectors; simulated telemetry ticks every 3 s "
                + "(transient {} leak every {} ticks).", BASELINE_MBAR.size(), LEAK_SECTOR, LEAK_PERIOD_TICKS);
    }

    @Scheduled(initialDelayString = "${vacops.demo.tick-ms:3000}", fixedRateString = "${vacops.demo.tick-ms:3000}")
    public void scheduledTick() {
        tick();
    }

    /** Starts a leak transient in the given sector lasting {@code durationTicks} ticks. */
    public synchronized void injectLeak(String sector, int durationTicks) {
        if (!BASELINE_MBAR.containsKey(sector)) {
            throw new IllegalArgumentException("unknown sector: " + sector);
        }
        leakSector = sector;
        leakTicksRemaining = Math.max(1, durationTicks);
    }

    /** Advances the simulation one step and ingests one reading per device (3 devices x 4 sectors). */
    public synchronized void tick() {
        tickCount++;
        if (leakTicksRemaining == 0 && tickCount % LEAK_PERIOD_TICKS == LEAK_START_TICK) {
            injectLeak(LEAK_SECTOR, LEAK_DURATION_TICKS);
        }

        Instant now = clock.instant();
        for (String sector : BASELINE_MBAR.keySet()) {
            double pressure = advancePressure(sector);
            boolean interlock = pressure >= INTERLOCK_SETPOINT_MBAR;
            String number = sector.substring(sector.indexOf('-') + 1);

            ingest(new TelemetrySample("VGP-" + number + "A", sector, "PENNING_GAUGE",
                    pressure, "NA", interlock, now));
            ingest(new TelemetrySample("VPI-" + number + "1", sector, "ION_PUMP",
                    pressure * ION_PUMP_READBACK_RATIO, "NA", interlock, now));
            ingest(new TelemetrySample("VVS-" + number, sector, "SECTOR_VALVE",
                    pressure, interlock ? "CLOSED" : "OPEN", interlock, now));
        }

        if (leakTicksRemaining > 0 && --leakTicksRemaining == 0) {
            leakSector = null;
        }
    }

    /** Returns the sector's measured pressure for this tick: leak rise or pump-down, plus gauge noise. */
    private double advancePressure(String sector) {
        double previous = sectorPressureMbar.get(sector);
        double next = sector.equals(leakSector)
                ? Math.min(LEAK_CEILING_MBAR, previous * LEAK_GROWTH_FACTOR + LEAK_INFLUX_MBAR)
                : Math.max(BASELINE_MBAR.get(sector), previous * PUMP_DOWN_FACTOR);
        sectorPressureMbar.put(sector, next);
        double jitter = Math.exp(random.nextDouble(-JITTER_LOG_SPAN, JITTER_LOG_SPAN));
        return next * jitter;
    }

    private void ingest(TelemetrySample sample) {
        TelemetrySample previous = repository.findLatestForDevice(sample.deviceId()).orElse(null);
        repository.saveSample(sample);
        alarmEvaluator.evaluate(sample, previous).forEach(repository::saveAlarm);
    }

    private static Map<String, Double> baselines() {
        Map<String, Double> baselines = new LinkedHashMap<>();
        baselines.put("SEC-12", 3.2e-10);
        baselines.put("SEC-34", 4.8e-10);
        baselines.put("SEC-56", 2.5e-10);
        baselines.put("SEC-78", 6.1e-10);
        return Collections.unmodifiableMap(baselines);
    }
}
