package io.vacops.adapters.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import io.vacops.domain.AlarmEvaluator;
import io.vacops.domain.AlarmEvent;
import io.vacops.domain.TelemetrySample;
import io.vacops.ports.TelemetryRepositoryPort;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

class KafkaTelemetryConsumerTest {

    private TelemetryRepositoryPort repository;
    private KafkaTelemetryConsumer consumer;

    @BeforeEach
    void setUp() {
        repository = mock(TelemetryRepositoryPort.class);

        // Make the mock behave like a store: findLatestForDevice returns whatever was last saved.
        Map<String, TelemetrySample> latestByDevice = new HashMap<>();
        doAnswer(invocation -> {
            TelemetrySample sample = invocation.getArgument(0);
            latestByDevice.put(sample.deviceId(), sample);
            return null;
        }).when(repository).saveSample(any());
        when(repository.findLatestForDevice(any()))
                .thenAnswer(invocation -> Optional.ofNullable(latestByDevice.get(invocation.<String>getArgument(0))));
        when(repository.saveAlarm(any())).thenAnswer(invocation -> invocation.getArgument(0));

        ObjectMapper objectMapper = JsonMapper.builder().findAndAddModules().build();
        consumer = new KafkaTelemetryConsumer(objectMapper, repository, new AlarmEvaluator());
    }

    @Test
    void savesValidPenningGaugeSampleAndRaisesCriticalPressureAlarm() {
        consumer.consume(penningPayload(2.8e-6, true, "2026-12-22T14:00:00Z"));

        verify(repository).saveSample(new TelemetrySample(
                "VGP-34A", "SEC-34", "PENNING_GAUGE", 2.8e-6, "NA", true, Instant.parse("2026-12-22T14:00:00Z")));

        List<AlarmEvent> alarms = savedAlarms(1);
        assertThat(alarms).singleElement().satisfies(alarm -> {
            assertThat(alarm.ruleCode()).isEqualTo("CRIT_UHV_PRESSURE");
            assertThat(alarm.severity()).isEqualTo(AlarmEvent.Severity.CRITICAL);
            assertThat(alarm.deviceId()).isEqualTo("VGP-34A");
            assertThat(alarm.sector()).isEqualTo("SEC-34");
            assertThat(alarm.createdAt()).isEqualTo(Instant.parse("2026-12-22T14:00:00Z"));
        });
    }

    @Test
    void raisesRapidPressureRiseAlarmForConsecutiveRisingPayloads() {
        consumer.consume(penningPayload(4.0e-10, false, "2026-12-22T14:00:00Z"));
        verify(repository, never()).saveAlarm(any());

        // dP/dt = (5.0e-7 - 4.0e-10) / 2 s ~= 2.5e-7 mbar/s, above the 5.0e-8 mbar/s rate-of-rise threshold
        consumer.consume(penningPayload(5.0e-7, false, "2026-12-22T14:00:02Z"));

        verify(repository, times(2)).saveSample(any());
        assertThat(savedAlarms(2))
                .extracting(AlarmEvent::ruleCode)
                .containsExactly("WARN_UHV_PRESSURE", "RAPID_PRESSURE_RISE");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{not-json",
            "",
            "[]",
            // Well-formed JSON that violates TelemetrySample invariants
            """
            {"deviceId":"VGP-34A","sector":"SEC-34","deviceKind":"PENNING_GAUGE","pressureMbar":-1.0,
             "valveState":"NA","interlockTripped":false,"timestamp":"2026-12-22T14:00:00Z"}
            """,
            """
            {"sector":"SEC-34","deviceKind":"PENNING_GAUGE","pressureMbar":2.8e-6,
             "valveState":"NA","interlockTripped":false,"timestamp":"2026-12-22T14:00:00Z"}
            """,
            """
            {"deviceId":"VGP-34A","sector":"SEC-34","deviceKind":"PENNING_GAUGE","pressureMbar":2.8e-6,
             "valveState":"NA","interlockTripped":false,"timestamp":"yesterday"}
            """
    })
    void dropsMalformedPayloadWithoutThrowingOrPersistingAnything(String payload) {
        assertThatCode(() -> consumer.consume(payload)).doesNotThrowAnyException();

        verify(repository, never()).saveSample(any());
        verify(repository, never()).saveAlarm(any());
    }

    @Test
    void keepsConsumingAfterAMalformedPayload() {
        consumer.consume("{not-json");
        consumer.consume(penningPayload(2.8e-6, true, "2026-12-22T14:00:00Z"));

        verify(repository).saveSample(any());
        assertThat(savedAlarms(1)).extracting(AlarmEvent::ruleCode).containsExactly("CRIT_UHV_PRESSURE");
    }

    private List<AlarmEvent> savedAlarms(int expectedCount) {
        ArgumentCaptor<AlarmEvent> captor = ArgumentCaptor.forClass(AlarmEvent.class);
        verify(repository, times(expectedCount)).saveAlarm(captor.capture());
        return captor.getAllValues();
    }

    private static String penningPayload(double pressureMbar, boolean interlockTripped, String timestamp) {
        return """
                {
                  "deviceId": "VGP-34A",
                  "sector": "SEC-34",
                  "deviceKind": "PENNING_GAUGE",
                  "pressureMbar": %s,
                  "valveState": "NA",
                  "interlockTripped": %s,
                  "timestamp": "%s"
                }
                """.formatted(pressureMbar, interlockTripped, timestamp);
    }
}
