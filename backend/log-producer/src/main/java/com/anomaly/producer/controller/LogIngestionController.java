package com.anomaly.producer.controller;

import com.anomaly.common.LogEvent;
import com.anomaly.producer.service.LogSimulatorService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * REST API for log ingestion.
 *
 * External log agents (Filebeat, Fluentd, etc.) POST to /api/logs/ingest.
 * The simulator toggle is also exposed here for demo convenience.
 */
@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class LogIngestionController {

    private final KafkaTemplate<String, LogEvent> kafkaTemplate;
    private final LogSimulatorService             simulatorService;

    private final String RAW_LOGS_TOPIC = "raw-logs";

    // ─── Single event ingestion ────────────────────────────────────────────────

    /**
     * Accepts a single LogEvent JSON body and publishes it to Kafka.
     * Returns 202 Accepted immediately — processing is async.
     */
    @PostMapping("/logs/ingest")
    public ResponseEntity<Map<String, String>> ingest(@RequestBody LogEvent event) {
        kafkaTemplate.send(RAW_LOGS_TOPIC, event.service(), event);
        log.debug("Ingested single event: id={} service={}", event.id(), event.service());
        return ResponseEntity.accepted().body(Map.of(
            "status",  "accepted",
            "eventId", event.id()
        ));
    }

    // ─── Batch ingestion ───────────────────────────────────────────────────────

    /**
     * Accepts up to 1000 log events in a single request.
     * Each event is published to Kafka with the service name as the partition key,
     * ensuring all events from one service land on the same partition (ordering guarantee).
     */
    @PostMapping("/logs/ingest/batch")
    public ResponseEntity<Map<String, Object>> ingestBatch(
            @RequestBody List<LogEvent> events) {

        if (events == null || events.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Empty batch"));
        }
        if (events.size() > 1000) {
            return ResponseEntity.badRequest().body(
                Map.of("error", "Batch size exceeds maximum of 1000 events"));
        }

        events.forEach(event ->
            kafkaTemplate.send(RAW_LOGS_TOPIC, event.service(), event));

        log.debug("Ingested batch of {} events", events.size());
        return ResponseEntity.accepted().body(Map.of(
            "status",  "accepted",
            "count",   events.size()
        ));
    }

    // ─── Simulator control ─────────────────────────────────────────────────────

    @GetMapping("/logs/simulate/start")
    public ResponseEntity<Map<String, Object>> startSimulator() {
        boolean started = simulatorService.start();
        return ResponseEntity.ok(Map.of(
            "running",     true,
            "alreadyRunning", !started,
            "message",     started ? "Simulator started" : "Simulator was already running"
        ));
    }

    @GetMapping("/logs/simulate/stop")
    public ResponseEntity<Map<String, Object>> stopSimulator() {
        boolean stopped = simulatorService.stop();
        return ResponseEntity.ok(Map.of(
            "running",    false,
            "eventsEmitted", simulatorService.getEventCount(),
            "message",    stopped ? "Simulator stopped" : "Simulator was not running"
        ));
    }

    @GetMapping("/logs/simulate/status")
    public ResponseEntity<Map<String, Object>> simulatorStatus() {
        return ResponseEntity.ok(Map.of(
            "running",       simulatorService.isRunning(),
            "eventsEmitted", simulatorService.getEventCount()
        ));
    }

    // ─── Health check ──────────────────────────────────────────────────────────

    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok(Map.of(
            "status",  "UP",
            "service", "log-producer"
        ));
    }
}
