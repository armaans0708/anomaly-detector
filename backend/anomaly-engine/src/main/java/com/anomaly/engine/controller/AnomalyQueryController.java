package com.anomaly.engine.controller;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;
import com.anomaly.engine.service.SseEmitterService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.*;

/**
 * REST API consumed by the React dashboard.
 *
 * All endpoints return JSON. The /stream endpoint returns Server-Sent Events.
 * CORS is configured to allow the React dev server (localhost:3000).
 */
@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@CrossOrigin(origins = {"http://localhost:3000", "http://localhost:80"})
public class AnomalyQueryController {

    private final ElasticsearchClient  esClient;
    private final SseEmitterService    sseEmitterService;

    // ─────────────────────────────────────────────────────────────────────────
    // SSE stream
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Server-Sent Events endpoint.
     * React connects here via EventSource and receives real-time anomaly events.
     */
    @GetMapping(value = "/anomalies/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamAnomalies() {
        return sseEmitterService.register();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Anomaly queries
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Paginated anomaly list with optional filters.
     *
     * @param from      Start time (epoch ms), defaults to 24h ago
     * @param to        End time (epoch ms), defaults to now
     * @param service   Filter by service name (exact match)
     * @param minScore  Minimum anomaly score (default 0.65)
     * @param page      Zero-based page number
     * @param size      Page size (max 100)
     */
    @GetMapping("/anomalies")
    public ResponseEntity<Map<String, Object>> getAnomalies(
            @RequestParam(defaultValue = "0") long from,
            @RequestParam(defaultValue = "0") long to,
            @RequestParam(required = false)   String service,
            @RequestParam(defaultValue = "0.65") double minScore,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        if (size > 100) size = 100;
        if (from == 0)  from = System.currentTimeMillis() - 24L * 60 * 60 * 1000;
        if (to   == 0)  to   = System.currentTimeMillis();

        try {
            long finalFrom = from;
            long finalTo   = to;
            double finalMinScore = minScore;
            String finalService = service;
            int finalSize = size;
            int finalPage = page;

            SearchResponse<Map> response = esClient.search(s -> {
                SearchRequest.Builder builder = s
                    .index("anomaly-logs-*")
                    .from(finalPage * finalSize)
                    .size(finalSize)
                    .sort(sort -> sort.field(f -> f.field("timestamp").order(SortOrder.Desc)))
                    .query(q -> q.bool(b -> {
                        b.filter(f -> f.range(r -> r
                            .field("timestamp")
                            .gte(co.elastic.clients.json.JsonData.of(finalFrom))
                            .lte(co.elastic.clients.json.JsonData.of(finalTo))
                        ));
                        b.filter(f -> f.range(r -> r
                            .field("anomalyScore")
                            .gte(co.elastic.clients.json.JsonData.of(finalMinScore))
                        ));
                        if (finalService != null && !finalService.isBlank()) {
                            b.filter(f -> f.term(t -> t
                                .field("service")
                                .value(finalService)
                            ));
                        }
                        return b;
                    }));
                return builder;
            }, Map.class);

            @SuppressWarnings("unchecked")
            List<Map<String, Object>> hits = response.hits().hits().stream()
                .map(Hit::source)
                .filter(Objects::nonNull)
                .map(m -> (Map<String, Object>) (Map<?, ?>) m)
                .toList();

            long total = response.hits().total() != null
                ? response.hits().total().value() : 0;

            return ResponseEntity.ok(Map.of(
                "data",        hits,
                "total",       total,
                "page",        page,
                "size",        finalSize,
                "totalPages",  (int) Math.ceil((double) total / finalSize)
            ));

        } catch (Exception ex) {
            log.error("Error querying anomalies: {}", ex.getMessage());
            return ResponseEntity.ok(Map.of(
                "data",  List.of(),
                "total", 0,
                "error", ex.getMessage()
            ));
        }
    }

    /**
     * Aggregate statistics for the dashboard header cards.
     */
    @GetMapping("/anomalies/stats")
    public ResponseEntity<Map<String, Object>> getStats() {
        long since = System.currentTimeMillis() - 24L * 60 * 60 * 1000;

        try {
            // Total logs in 24h
            long totalLogs = countDocs("anomaly-logs-*", since, 0.0, null);
            // Flagged anomalies
            long anomalyCount = countDocs("anomaly-logs-*", since, 0.65, null);
            // Critical anomalies
            long criticalCount = countDocs("anomaly-logs-*", since, 0.85, null);

            double anomalyRate = totalLogs > 0
                ? (double) anomalyCount / totalLogs * 100 : 0.0;

            // Recent critical events (last 10)
            List<Map<String, Object>> recentCritical = queryRecentCritical(since);

            // Top affected services
            List<Map<String, Object>> topServices = queryTopServices(since);

            return ResponseEntity.ok(Map.of(
                "totalLogs",      totalLogs,
                "anomalyCount",   anomalyCount,
                "criticalCount",  criticalCount,
                "anomalyRate",    Math.round(anomalyRate * 100.0) / 100.0,
                "topAffectedServices", topServices,
                "recentCritical", recentCritical,
                "modelReady",     true,
                "connectedClients", sseEmitterService.getConnectedClients()
            ));

        } catch (Exception ex) {
            log.error("Error computing stats: {}", ex.getMessage());
            return ResponseEntity.ok(Map.of(
                "totalLogs",    0L,
                "anomalyCount", 0L,
                "anomalyRate",  0.0,
                "error",        ex.getMessage()
            ));
        }
    }

    /**
     * List of all unique services that have appeared in the logs.
     */
    @GetMapping("/services")
    public ResponseEntity<List<String>> getServices() {
        try {
            SearchResponse<Map> response = esClient.search(s -> s
                .index("anomaly-logs-*")
                .size(0)
                .aggregations("services", a -> a
                    .terms(t -> t.field("service").size(50))
                ), Map.class);

            List<String> services = response.aggregations()
                .get("services")
                .sterms()
                .buckets()
                .array()
                .stream()
                .map(b -> b.key().stringValue())
                .toList();

            return ResponseEntity.ok(services);

        } catch (Exception ex) {
            log.error("Error listing services: {}", ex.getMessage());
            return ResponseEntity.ok(List.of());
        }
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok(Map.of(
            "status",  "UP",
            "service", "anomaly-engine"
        ));
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Helpers
    // ─────────────────────────────────────────────────────────────────────────

    private long countDocs(String index, long since, double minScore, String service) throws Exception {
        SearchResponse<Void> response = esClient.search(s -> {
            var b = s.index(index).size(0).query(q -> q.bool(bq -> {
                bq.filter(f -> f.range(r -> r
                    .field("timestamp")
                    .gte(co.elastic.clients.json.JsonData.of(since))
                ));
                if (minScore > 0) {
                    bq.filter(f -> f.range(r -> r
                        .field("anomalyScore")
                        .gte(co.elastic.clients.json.JsonData.of(minScore))
                    ));
                }
                if (service != null) {
                    bq.filter(f -> f.term(t -> t.field("service").value(service)));
                }
                return bq;
            }));
            return b;
        }, Void.class);

        return response.hits().total() != null ? response.hits().total().value() : 0;
    }

    private List<Map<String, Object>> queryRecentCritical(long since) throws Exception {
        SearchResponse<Map> response = esClient.search(s -> s
            .index("anomaly-alerts")
            .size(10)
            .sort(sort -> sort.field(f -> f.field("timestamp").order(SortOrder.Desc)))
            .query(q -> q.bool(b -> b
                .filter(f -> f.range(r -> r
                    .field("timestamp")
                    .gte(co.elastic.clients.json.JsonData.of(since))
                ))
                .filter(f -> f.range(r -> r
                    .field("anomalyScore")
                    .gte(co.elastic.clients.json.JsonData.of(0.85))
                ))
            )), Map.class);

        return response.hits().hits().stream()
            .map(Hit::source)
            .filter(Objects::nonNull)
            .map(m -> (Map<String, Object>) (Map<?, ?>) m)
            .toList();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> queryTopServices(long since) throws Exception {
        SearchResponse<Map> response = esClient.search(s -> s
            .index("anomaly-logs-*")
            .size(0)
            .query(q -> q.bool(b -> b
                .filter(f -> f.range(r -> r
                    .field("timestamp")
                    .gte(co.elastic.clients.json.JsonData.of(since))
                ))
                .filter(f -> f.range(r -> r
                    .field("anomalyScore")
                    .gte(co.elastic.clients.json.JsonData.of(0.65))
                ))
            ))
            .aggregations("by_service", a -> a
                .terms(t -> t.field("service").size(10))
                .aggregations("avg_score", aa -> aa
                    .avg(avg -> avg.field("anomalyScore"))
                )
            ), Map.class);

        return response.aggregations()
            .get("by_service")
            .sterms()
            .buckets()
            .array()
            .stream()
            .map(bucket -> {
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("service",      bucket.key().stringValue());
                entry.put("anomalyCount", bucket.docCount());
                entry.put("avgScore",
                    bucket.aggregations().get("avg_score").avg().value());
                return entry;
            })
            .toList();
    }
}
