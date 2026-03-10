package com.anomaly.engine.service;

import com.anomaly.common.AnomalyScore;
import com.anomaly.common.LogEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Manages Server-Sent Event (SSE) connections from React dashboard clients.
 *
 * Each browser tab that opens the dashboard registers an SseEmitter here.
 * When an anomaly is detected, it's broadcast to ALL connected clients.
 *
 * CopyOnWriteArrayList is used because:
 * - Reads (iterating to broadcast) are far more frequent than writes (connect/disconnect)
 * - Thread safety without blocking reads
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SseEmitterService {

    private final ObjectMapper objectMapper;

    /** All currently-connected SSE clients */
    private final CopyOnWriteArrayList<SseEmitter> emitters = new CopyOnWriteArrayList<>();

    /**
     * Register a new SSE connection. Called by the REST controller when
     * a React client hits GET /api/anomalies/stream.
     */
    public SseEmitter register() {
        SseEmitter emitter = new SseEmitter(Long.MAX_VALUE);  // No timeout

        emitter.onCompletion(() -> {
            emitters.remove(emitter);
            log.debug("SSE client disconnected — {} clients remaining", emitters.size());
        });
        emitter.onTimeout(() -> {
            emitters.remove(emitter);
            log.debug("SSE client timed out — {} clients remaining", emitters.size());
        });
        emitter.onError(ex -> {
            emitters.remove(emitter);
            log.debug("SSE client error: {}", ex.getMessage());
        });

        emitters.add(emitter);
        log.debug("New SSE client connected — {} clients total", emitters.size());

        // Send an initial "connected" event so the client knows the stream is live
        try {
            emitter.send(SseEmitter.event()
                .name("connected")
                .data("{\"status\":\"connected\",\"clients\":" + emitters.size() + "}"));
        } catch (IOException ex) {
            emitters.remove(emitter);
        }

        return emitter;
    }

    /**
     * Broadcast an anomaly event to all connected SSE clients.
     * Dead emitters are removed on send failure.
     */
    public void broadcast(LogEvent event, AnomalyScore score) {
        if (emitters.isEmpty()) return;

        Map<String, Object> payload = buildPayload(event, score);

        String json;
        try {
            json = objectMapper.writeValueAsString(payload);
        } catch (Exception ex) {
            log.error("Failed to serialize SSE payload: {}", ex.getMessage());
            return;
        }

        List<SseEmitter> deadEmitters = new java.util.ArrayList<>();

        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event()
                    .name("anomaly")
                    .data(json));
            } catch (IOException ex) {
                // Client disconnected mid-stream
                deadEmitters.add(emitter);
            }
        }

        if (!deadEmitters.isEmpty()) {
            emitters.removeAll(deadEmitters);
            log.debug("Removed {} dead SSE emitters", deadEmitters.size());
        }
    }

    private Map<String, Object> buildPayload(LogEvent event, AnomalyScore score) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId",        event.id());
        payload.put("service",        event.service());
        payload.put("level",          event.level());
        payload.put("message",        event.message());
        payload.put("statusCode",     event.statusCode());
        payload.put("responseTimeMs", event.responseTimeMs());
        payload.put("timestamp",      event.timestamp());
        payload.put("host",           event.host());
        payload.put("anomalyScore",   score.score());
        payload.put("isCritical",     score.isCritical());
        payload.put("severity",       score.severityLabel());
        return payload;
    }

    public int getConnectedClients() { return emitters.size(); }
}
