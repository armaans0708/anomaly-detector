package com.anomaly.common;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.Map;

/**
 * Core log event DTO shared between log-producer and anomaly-engine services.
 * Represents a single log entry emitted by any microservice in the platform.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record LogEvent(
    String id,                          // UUID — globally unique event identifier
    String service,                     // Originating service (e.g., "payment-service")
    String level,                       // Log level: INFO, WARN, ERROR, FATAL
    String message,                     // Human-readable log message
    int statusCode,                     // HTTP response code if applicable (0 if N/A)
    double responseTimeMs,              // Request latency in milliseconds
    long timestamp,                     // Unix epoch milliseconds
    String host,                        // Hostname or pod name that emitted the log
    Map<String, String> metadata        // Arbitrary key-value pairs (trace ID, user ID, etc.)
) {
    /**
     * Convenience factory — creates a minimal LogEvent without metadata.
     */
    public static LogEvent of(String id, String service, String level,
                               String message, int statusCode,
                               double responseTimeMs, long timestamp, String host) {
        return new LogEvent(id, service, level, message, statusCode,
                            responseTimeMs, timestamp, host, Map.of());
    }
}
