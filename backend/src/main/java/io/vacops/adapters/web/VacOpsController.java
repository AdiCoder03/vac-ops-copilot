package io.vacops.adapters.web;

import io.vacops.copilot.CopilotRequest;
import io.vacops.copilot.CopilotResponse;
import io.vacops.copilot.CopilotService;
import io.vacops.domain.AlarmEvaluator;
import io.vacops.domain.AlarmEvent;
import io.vacops.domain.TelemetrySample;
import io.vacops.ports.TelemetryRepositoryPort;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = {"http://localhost:5173", "http://127.0.0.1:5173"})
public class VacOpsController {

    private final TelemetryRepositoryPort repository;
    private final AlarmEvaluator alarmEvaluator;
    private final CopilotService copilotService;

    public VacOpsController(
            TelemetryRepositoryPort repository,
            AlarmEvaluator alarmEvaluator,
            CopilotService copilotService
    ) {
        this.repository = repository;
        this.alarmEvaluator = alarmEvaluator;
        this.copilotService = copilotService;
    }

    @GetMapping("/sectors/summary")
    public List<TelemetrySample> sectorSummary(@RequestParam(required = false) String sector) {
        return repository.findLatestPerDevice(sector);
    }

    @GetMapping("/telemetry")
    public List<TelemetrySample> recentTelemetry(
            @RequestParam String sector,
            @RequestParam(defaultValue = "50") int limit
    ) {
        return repository.findRecentBySector(sector, Math.min(limit, 500));
    }

    @PostMapping("/telemetry/ingest")
    public ResponseEntity<Map<String, Object>> ingestSample(@RequestBody TelemetrySample sample) {
        TelemetrySample previous = repository.findLatestForDevice(sample.deviceId()).orElse(null);
        repository.saveSample(sample);
        List<AlarmEvent> alarms = alarmEvaluator.evaluate(sample, previous)
                .stream().map(repository::saveAlarm).toList();
        return ResponseEntity.ok(Map.of("accepted", true, "alarmsTriggered", alarms.size()));
    }

    @GetMapping("/alarms")
    public List<AlarmEvent> openAlarms(@RequestParam(defaultValue = "30") int limit) {
        return repository.findOpenAlarms(Math.min(limit, 200));
    }

    @PostMapping("/alarms/{id}/ack")
    public ResponseEntity<Map<String, Object>> acknowledgeAlarm(@PathVariable long id) {
        boolean ok = repository.acknowledgeAlarm(id);
        return ok ? ResponseEntity.ok(Map.of("acknowledged", true, "id", id))
                : ResponseEntity.notFound().build();
    }

    @PostMapping("/copilot/ask")
    public CopilotResponse askCopilot(@Valid @RequestBody CopilotRequest request) {
        return copilotService.ask(request);
    }
}
