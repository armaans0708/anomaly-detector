package com.anomaly.producer.service;

import com.anomaly.common.LogEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Simulates realistic log traffic from multiple microservices.
 *
 * Traffic distribution:
 *   85% normal  — INFO/WARN, 200-299 status, 10-300ms response time
 *   10% soft    — ERROR, 500 status, 500-2000ms response time
 *    5% hard    — FATAL, 503 status, >5000ms, burst patterns
 *
 * The simulator is toggled via REST endpoints; auto-starts in dev profile.
 */
@Slf4j
@Service
public class LogSimulatorService {

    private static final String[] SERVICES = {
        "payment-service", "auth-service", "order-service",
        "inventory-service", "notification-service", "api-gateway",
        "user-service", "search-service"
    };

    private static final String[] HOSTS = {
        "pod-a1b2c3", "pod-d4e5f6", "pod-g7h8i9",
        "pod-j0k1l2", "pod-m3n4o5"
    };

    private static final String[] NORMAL_MESSAGES = {
        "Request processed successfully",
        "Cache hit for key: user-session-%d",
        "Database query completed in %dms",
        "Health check passed",
        "Token validated for user %d",
        "Order %d confirmed",
        "Inventory updated: SKU-%d",
        "Email notification sent to user %d"
    };

    private static final String[] ERROR_MESSAGES = {
        "Database connection timeout after %dms",
        "Upstream service unavailable: dependency-service",
        "Redis cache miss, falling back to DB — latency spike detected",
        "Payment gateway returned error code 5001",
        "Authentication token expired for user %d",
        "Circuit breaker OPEN for downstream call",
        "Request queue overflow — dropping low-priority events"
    };

    private static final String[] FATAL_MESSAGES = {
        "OutOfMemoryError: Java heap space — service degraded",
        "Database connection pool exhausted — all 50 connections in use",
        "SSL certificate validation failed — possible MITM attack",
        "Disk I/O saturation: write latency >10s, data loss possible",
        "Cascading failure detected: 3 upstream services unreachable",
        "CRITICAL: Authentication flood detected — 500 failed logins/minute"
    };

    private final KafkaTemplate<String, LogEvent> kafkaTemplate;
    private final String rawLogsTopic;
    private final Random random = new Random();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicLong eventCounter = new AtomicLong(0);

    @Value("${app.simulator.normal-ratio:0.85}")
    private double normalRatio;

    @Value("${app.simulator.soft-anomaly-ratio:0.10}")
    private double softAnomalyRatio;

    public LogSimulatorService(
            KafkaTemplate<String, LogEvent> kafkaTemplate,
            @Value("${app.kafka.topic.raw-logs}") String rawLogsTopic) {
        this.kafkaTemplate = kafkaTemplate;
        this.rawLogsTopic = rawLogsTopic;
    }

    /**
     * Scheduled every 200ms. Generates one log event and publishes to Kafka.
     * Occasionally bursts 5-10 events to simulate traffic spikes.
     */
    @Scheduled(fixedRateString = "${app.simulator.interval-ms:200}")
    public void emitLog() {
        if (!running.get()) return;

        // Occasionally burst to simulate realistic traffic spikes
        int count = (random.nextDouble() < 0.05) ? random.nextInt(9) + 2 : 1;

        for (int i = 0; i < count; i++) {
            LogEvent event = generateEvent();
            kafkaTemplate.send(rawLogsTopic, event.service(), event)
                .whenComplete((result, ex) -> {
                    if (ex != null) {
                        log.error("Failed to publish log event: {}", ex.getMessage());
                    }
                });
            eventCounter.incrementAndGet();
        }
    }

    private LogEvent generateEvent() {
        double roll = random.nextDouble();

        if (roll < normalRatio) {
            return buildNormalEvent();
        } else if (roll < normalRatio + softAnomalyRatio) {
            return buildSoftAnomalyEvent();
        } else {
            return buildHardAnomalyEvent();
        }
    }

    private LogEvent buildNormalEvent() {
        String service = randomElement(SERVICES);
        String level   = random.nextDouble() < 0.95 ? "INFO" : "WARN";
        int    status  = 200 + random.nextInt(100);
        double latency = 10 + random.nextDouble() * 290;  // 10-300ms
        String message = String.format(randomElement(NORMAL_MESSAGES), random.nextInt(9999));

        return new LogEvent(
            UUID.randomUUID().toString(),
            service, level, message, status, latency,
            System.currentTimeMillis(),
            randomElement(HOSTS),
            Map.of("traceId", UUID.randomUUID().toString().substring(0, 8))
        );
    }

    private LogEvent buildSoftAnomalyEvent() {
        String service = randomElement(SERVICES);
        double latency = 500 + random.nextDouble() * 1500;  // 500-2000ms
        String message = String.format(randomElement(ERROR_MESSAGES), random.nextInt(9999));

        return new LogEvent(
            UUID.randomUUID().toString(),
            service, "ERROR", message, 500, latency,
            System.currentTimeMillis(),
            randomElement(HOSTS),
            Map.of(
                "traceId",   UUID.randomUUID().toString().substring(0, 8),
                "errorCode", "ERR-" + (5000 + random.nextInt(999))
            )
        );
    }

    private LogEvent buildHardAnomalyEvent() {
        // Hard anomalies concentrate on a single "sick" service for realism
        String service = SERVICES[random.nextInt(3)];  // First 3 are "critical path"
        double latency = 5000 + random.nextDouble() * 10000;  // 5-15 seconds
        String message = randomElement(FATAL_MESSAGES);

        return new LogEvent(
            UUID.randomUUID().toString(),
            service, "FATAL", message, 503, latency,
            System.currentTimeMillis(),
            randomElement(HOSTS),
            Map.of(
                "traceId",     UUID.randomUUID().toString().substring(0, 8),
                "errorCode",   "FATAL-" + random.nextInt(999),
                "alertFired",  "true"
            )
        );
    }

    private <T> T randomElement(T[] array) {
        return array[random.nextInt(array.length)];
    }

    // ---- Control methods called by REST controller ----

    public boolean start() {
        boolean started = running.compareAndSet(false, true);
        if (started) log.info("Log simulator STARTED");
        return started;
    }

    public boolean stop() {
        boolean stopped = running.compareAndSet(true, false);
        if (stopped) log.info("Log simulator STOPPED — {} events emitted", eventCounter.get());
        return stopped;
    }

    public boolean isRunning() { return running.get(); }
    public long    getEventCount() { return eventCounter.get(); }
}
