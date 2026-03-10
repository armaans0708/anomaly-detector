package com.anomaly.engine.service;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.core.BulkRequest;
import co.elastic.clients.elasticsearch.core.BulkResponse;
import co.elastic.clients.elasticsearch.core.bulk.BulkResponseItem;
import com.anomaly.common.AnomalyScore;
import com.anomaly.common.LogEvent;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.StringReader;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Indexes log events and anomaly scores to Elasticsearch.
 *
 * Uses a bulk buffer to minimize network round-trips. The buffer is flushed:
 *   - Every 500ms (scheduled)
 *   - When the buffer reaches 100 documents
 *
 * Index naming: anomaly-logs-YYYY-MM-DD (daily rotation).
 * NOTE: We deliberately avoid the "logs-*" prefix because Elasticsearch 8
 * reserves that pattern for built-in data streams, which only allow
 * op_type=create and reject the standard index operation we use here.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ElasticsearchIndexingService {

    // Use "anomaly-logs-" prefix — avoids ES8 reserved "logs-*" data stream pattern
    private static final String INDEX_PREFIX = "anomaly-logs-";
    private static final String ALERTS_INDEX = "anomaly-alerts";

    private static final DateTimeFormatter INDEX_DATE_FMT =
        DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneId.systemDefault());

    @Value("${app.elasticsearch.bulk-flush-docs:100}")
    private int bulkFlushDocs;

    private final ElasticsearchClient esClient;

    private final CopyOnWriteArrayList<IndexableDocument> buffer = new CopyOnWriteArrayList<>();

    // ─────────────────────────────────────────────────────────────────────────
    // Initialization
    // ─────────────────────────────────────────────────────────────────────────

    @PostConstruct
    public void initIndexTemplate() {
        try {
            String templateBody = """
                {
                  "index_patterns": ["anomaly-logs-*", "anomaly-alerts"],
                  "mappings": {
                    "properties": {
                      "id":             { "type": "keyword" },
                      "service":        { "type": "keyword" },
                      "level":          { "type": "keyword" },
                      "message":        { "type": "text", "analyzer": "standard" },
                      "statusCode":     { "type": "integer" },
                      "responseTimeMs": { "type": "float" },
                      "timestamp":      { "type": "date", "format": "epoch_millis" },
                      "host":           { "type": "keyword" },
                      "anomalyScore":   { "type": "float" },
                      "isFlagged":      { "type": "boolean" },
                      "isCritical":     { "type": "boolean" },
                      "severity":       { "type": "keyword" }
                    }
                  },
                  "settings": {
                    "number_of_shards":   1,
                    "number_of_replicas": 0,
                    "refresh_interval":   "5s"
                  }
                }
                """;

            esClient.indices().putIndexTemplate(t -> t
                .name("anomaly-detector-template")
                .withJson(new StringReader(templateBody))
            );
            log.info("Elasticsearch index template applied (pattern: anomaly-logs-*)");
        } catch (Exception ex) {
            log.warn("Could not apply ES template (ES may not be ready yet): {}", ex.getMessage());
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Buffering
    // ─────────────────────────────────────────────────────────────────────────

    public void bufferForIndexing(LogEvent event, AnomalyScore score) {
        buffer.add(new IndexableDocument(event, score));
        if (buffer.size() >= bulkFlushDocs) {
            flushBuffer();
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Scheduled flush
    // ─────────────────────────────────────────────────────────────────────────

    @Scheduled(fixedDelayString = "${app.elasticsearch.bulk-flush-ms:500}")
    public void scheduledFlush() {
        if (!buffer.isEmpty()) {
            flushBuffer();
        }
    }

    private synchronized void flushBuffer() {
        if (buffer.isEmpty()) return;

        List<IndexableDocument> toFlush = new ArrayList<>(buffer);
        buffer.clear();

        try {
            bulkIndex(toFlush);
        } catch (Exception ex) {
            log.error("Bulk indexing failed — {} docs lost: {}", toFlush.size(), ex.getMessage());
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Bulk indexing
    // ─────────────────────────────────────────────────────────────────────────

    private void bulkIndex(List<IndexableDocument> docs) throws IOException {
        BulkRequest.Builder bulkBuilder = new BulkRequest.Builder();

        for (IndexableDocument doc : docs) {
            String indexName = INDEX_PREFIX + INDEX_DATE_FMT.format(
                Instant.ofEpochMilli(doc.event().timestamp()));

            Map<String, Object> document = buildDocument(doc.event(), doc.score());

            bulkBuilder.operations(op -> op
                .index(idx -> idx
                    .index(indexName)
                    .id(doc.event().id())
                    .document(document)
                )
            );

            // Also write to anomaly-alerts index if flagged
            if (doc.score().isFlagged()) {
                bulkBuilder.operations(op -> op
                    .index(idx -> idx
                        .index(ALERTS_INDEX)
                        .id(doc.event().id() + "-alert")
                        .document(document)
                    )
                );
            }
        }

        BulkResponse response = esClient.bulk(bulkBuilder.build());

        if (response.errors()) {
            long errorCount = response.items().stream()
                .filter(item -> item.error() != null)
                .count();
            log.warn("Bulk index completed with {} errors out of {} docs", errorCount, docs.size());
            response.items().stream()
                .filter(item -> item.error() != null)
                .limit(3)
                .forEach(item -> log.warn("  ES error: {}", item.error().reason()));
        } else {
            log.debug("Bulk indexed {} documents", docs.size());
        }
    }

    private Map<String, Object> buildDocument(LogEvent event, AnomalyScore score) {
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("id",             event.id());
        doc.put("service",        event.service());
        doc.put("level",          event.level());
        doc.put("message",        event.message());
        doc.put("statusCode",     event.statusCode());
        doc.put("responseTimeMs", event.responseTimeMs());
        doc.put("timestamp",      event.timestamp());
        doc.put("host",           event.host());
        doc.put("metadata",       event.metadata());
        doc.put("anomalyScore",   score.score());
        doc.put("isFlagged",      score.isFlagged());
        doc.put("isCritical",     score.isCritical());
        doc.put("severity",       score.severityLabel());
        doc.put("scoredAt",       score.scoredAt());
        return doc;
    }

    private record IndexableDocument(LogEvent event, AnomalyScore score) {}
}
