package com.anomaly.engine.consumer;

import com.anomaly.common.AnomalyScore;
import com.anomaly.common.LogEvent;
import com.anomaly.engine.scorer.IsolationForestScorer;
import com.anomaly.engine.service.AnomalyAlertService;
import com.anomaly.engine.service.ElasticsearchIndexingService;
import com.anomaly.engine.service.SseEmitterService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Kafka consumer that forms the entry point of the anomaly detection pipeline.
 *
 * Processing pipeline per batch:
 *   1. Extract features from each LogEvent
 *   2. Score with Isolation Forest
 *   3. Async-index to Elasticsearch (fire-and-forget with bulk buffer)
 *   4. If flagged → trigger rate-limited alert
 *   5. Push to SSE stream for connected React clients
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LogConsumerService {

    private final IsolationForestScorer     scorer;
    private final ElasticsearchIndexingService esIndexer;
    private final AnomalyAlertService       alertService;
    private final SseEmitterService         sseEmitterService;

    /**
     * Batch Kafka listener — processes up to 100 messages per poll.
     *
     * `containerFactory = "batchFactory"` is configured in KafkaConsumerConfig.
     * Batch mode reduces per-message overhead and enables efficient bulk indexing.
     */
    @KafkaListener(
        topics         = "${app.kafka.topic.raw-logs:raw-logs}",
        groupId        = "anomaly-engine",
        containerFactory = "batchFactory"
    )
    public void consumeBatch(
            List<LogEvent> events,
            @Header(KafkaHeaders.RECEIVED_PARTITION) List<Integer> partitions,
            @Header(KafkaHeaders.OFFSET) List<Long> offsets) {

        log.debug("Received batch: {} events from partitions {}", events.size(), partitions);

        for (int i = 0; i < events.size(); i++) {
            LogEvent event = events.get(i);
            if (event == null) continue;

            try {
                processEvent(event);
            } catch (Exception ex) {
                log.error("Error processing event id={} at offset={}: {}",
                    event.id(), offsets.get(i), ex.getMessage(), ex);
                // Continue processing remaining events — don't let one bad event kill the batch
            }
        }
    }

    private void processEvent(LogEvent event) {
        // 1. Score the event
        AnomalyScore anomalyScore = scorer.score(event);

        // 2. Buffer for async bulk indexing to Elasticsearch
        esIndexer.bufferForIndexing(event, anomalyScore);

        // 3. Alert if score exceeds warning threshold
        if (anomalyScore.isFlagged()) {
            log.info("ANOMALY DETECTED — service={} score={} severity={} message={}",
                event.service(), anomalyScore.score(),
                anomalyScore.severityLabel(), event.message());
            alertService.handleAnomaly(event, anomalyScore);
        }

        // 4. Push to SSE stream (only flagged events to reduce frontend noise)
        if (anomalyScore.isFlagged()) {
            sseEmitterService.broadcast(event, anomalyScore);
        }
    }
}
