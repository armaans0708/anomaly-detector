package com.anomaly.engine.scorer;

import com.anomaly.common.AnomalyScore;
import com.anomaly.common.LogEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * ═══════════════════════════════════════════════════════════════════════════
 * ISOLATION FOREST ANOMALY SCORER
 * ═══════════════════════════════════════════════════════════════════════════
 *
 * HOW ISOLATION FOREST WORKS:
 *
 * The key insight: anomalies are rare AND different — they are easier to
 * "isolate" from the rest of the data than normal points.
 *
 * 1. BUILD PHASE: Sample 256 points from a sliding window of recent logs.
 *    For each of 100 trees, randomly pick a feature, randomly pick a split
 *    value between min and max of that feature, and recursively partition
 *    the data until each point is isolated (in its own leaf).
 *
 * 2. SCORE PHASE: For a new event, traverse all 100 trees and count how
 *    many splits (edges) it takes to isolate it. Anomalies require very
 *    few splits because they occupy sparse regions of feature space.
 *    Normal points require many splits because they cluster together.
 *
 * 3. NORMALIZE: The raw average path length is normalized against c(n),
 *    the expected path length for a random Binary Search Tree of size n.
 *    This gives a score in [0, 1] where values near 1.0 are anomalies.
 *
 * Feature vector per log event:
 *   [0] responseTimeMs  — raw latency (high = suspicious)
 *   [1] statusCategory  — 0=2xx, 1=4xx, 2=5xx, 3=other
 *   [2] levelEncoding   — 0=INFO, 1=WARN, 2=ERROR, 3=FATAL
 *   [3] hourOfDay       — 0-23 (catches off-hours anomalies)
 * ═══════════════════════════════════════════════════════════════════════════
 */
@Slf4j
@Component
public class IsolationForestScorer {

    // ── Algorithm hyperparameters ─────────────────────────────────────────────
    private static final int    NUM_TREES       = 100;   // More trees = more stable scores
    private static final int    SAMPLE_SIZE     = 256;   // Sub-sample for each tree (paper recommends 256)
    private static final int    WINDOW_SIZE     = 1000;  // Sliding window of recent events
    private static final int    MAX_DEPTH       = 12;    // log2(256) ≈ 8; extra headroom

    private static final int    FEATURES        = 4;

    // ── Mutable state ─────────────────────────────────────────────────────────
    private final Deque<double[]> slidingWindow  = new ArrayDeque<>(WINDOW_SIZE + 1);
    private       IsolationTree[] forest;
    private       boolean         modelReady     = false;
    private       long            observedEvents = 0;

    // Rebuild model after every N new observations to adapt to drift
    private static final int REBUILD_INTERVAL = 200;

    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final Random random = new Random(42);  // Seeded for reproducibility in tests

    // ─────────────────────────────────────────────────────────────────────────
    // Public API
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Score a log event and return its anomaly score.
     *
     * If the model isn't ready yet (not enough baseline data), returns a
     * conservative score based on simple heuristics so processing can continue.
     */
    public AnomalyScore score(LogEvent event) {
        double[] features = extractFeatures(event);
        updateBaseline(features);

        double rawScore;
        lock.readLock().lock();
        try {
            if (!modelReady) {
                rawScore = heuristicScore(event);
            } else {
                rawScore = computeIsolationScore(features);
            }
        } finally {
            lock.readLock().unlock();
        }

        log.debug("Scored event id={} service={} score={}", event.id(), event.service(), rawScore);
        return AnomalyScore.of(event.id(), rawScore);
    }

    /**
     * Update the sliding window with new features and rebuild forest if needed.
     */
    public void updateBaseline(double[] features) {
        lock.writeLock().lock();
        try {
            if (slidingWindow.size() >= WINDOW_SIZE) {
                slidingWindow.pollFirst();  // Evict oldest observation
            }
            slidingWindow.addLast(features);
            observedEvents++;

            // Rebuild forest periodically to capture distribution drift
            if (observedEvents % REBUILD_INTERVAL == 0 && slidingWindow.size() >= SAMPLE_SIZE) {
                rebuildForest();
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Feature Extraction
    // ─────────────────────────────────────────────────────────────────────────

    double[] extractFeatures(LogEvent event) {
        return new double[] {
            normalizeLatency(event.responseTimeMs()),
            encodeStatusCode(event.statusCode()),
            encodeLogLevel(event.level()),
            extractHourOfDay(event.timestamp())
        };
    }

    /** Normalize latency to roughly [0, 1] using a log scale */
    private double normalizeLatency(double ms) {
        if (ms <= 0) return 0.0;
        // log1p prevents log(0); divide by log(15001) to bring 15000ms → ~1.0
        return Math.min(Math.log1p(ms) / Math.log1p(15000), 1.0);
    }

    private double encodeStatusCode(int code) {
        if (code >= 200 && code < 300) return 0.0;
        if (code >= 400 && code < 500) return 0.5;
        if (code >= 500)               return 1.0;
        return 0.25;  // Unknown/other
    }

    private double encodeLogLevel(String level) {
        return switch (level == null ? "" : level.toUpperCase()) {
            case "INFO"  -> 0.0;
            case "WARN"  -> 0.33;
            case "ERROR" -> 0.67;
            case "FATAL" -> 1.0;
            default      -> 0.0;
        };
    }

    /** Extract hour-of-day, normalized to [0, 1] */
    private double extractHourOfDay(long timestampMs) {
        int hour = Instant.ofEpochMilli(timestampMs)
            .atZone(ZoneId.systemDefault())
            .getHour();
        return hour / 23.0;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Forest Building
    // ─────────────────────────────────────────────────────────────────────────

    /** Rebuild all trees using bootstrap samples from the sliding window. */
    private void rebuildForest() {
        double[][] data = slidingWindow.toArray(new double[0][]);
        forest = new IsolationTree[NUM_TREES];

        for (int t = 0; t < NUM_TREES; t++) {
            double[][] sample = bootstrapSample(data, SAMPLE_SIZE);
            forest[t] = new IsolationTree(sample, 0, MAX_DEPTH, random);
        }

        modelReady = true;
        log.debug("Rebuilt Isolation Forest: {} trees, {} window samples", NUM_TREES, data.length);
    }

    /** Random sampling with replacement */
    private double[][] bootstrapSample(double[][] data, int n) {
        double[][] sample = new double[n][];
        for (int i = 0; i < n; i++) {
            sample[i] = data[random.nextInt(data.length)];
        }
        return sample;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Scoring
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Compute the normalized anomaly score for a feature vector.
     *
     * Formula (from Liu et al. 2008):
     *   s(x, n) = 2^( -E[h(x)] / c(n) )
     *
     * Where:
     *   h(x) = average path length across all trees
     *   c(n) = expected path length of unsuccessful BST search = 2*H(n-1) - 2*(n-1)/n
     *   H(i) = harmonic number ≈ ln(i) + 0.5772 (Euler-Mascheroni constant)
     */
    private double computeIsolationScore(double[] features) {
        double totalPathLength = 0.0;

        for (IsolationTree tree : forest) {
            totalPathLength += tree.pathLength(features, 0);
        }

        double avgPathLength = totalPathLength / NUM_TREES;
        double cn            = averagePathLength(SAMPLE_SIZE);

        // Score = 2^(-avgPath / c(n)); anomalies score near 1, normal near 0.5
        double score = Math.pow(2.0, -(avgPathLength / cn));

        // Rescale from roughly [0.3, 1.0] to [0.0, 1.0] for cleaner display
        return Math.max(0.0, Math.min(1.0, (score - 0.4) / 0.6));
    }

    /**
     * Expected average path length c(n) for a random BST with n nodes.
     * Used to normalize path lengths across trees built on different sample sizes.
     *
     * c(n) = 2 * H(n-1) - (2*(n-1)/n)
     * H(i) = harmonic approximation: ln(i) + 0.5772156649 (Euler-Mascheroni)
     */
    double averagePathLength(int n) {
        if (n <= 1) return 0.0;
        if (n == 2) return 1.0;
        double harmonic = Math.log(n - 1) + 0.5772156649;  // Euler-Mascheroni constant
        return 2.0 * harmonic - (2.0 * (n - 1) / n);
    }

    /**
     * Fallback heuristic scoring before the model has enough data.
     * Purely rule-based — not ML. Used only for the first ~200 events.
     */
    private double heuristicScore(LogEvent event) {
        double score = 0.0;
        if (event.responseTimeMs() > 5000) score += 0.40;
        else if (event.responseTimeMs() > 1000) score += 0.20;
        else if (event.responseTimeMs() > 500)  score += 0.10;

        if ("FATAL".equalsIgnoreCase(event.level()))  score += 0.40;
        else if ("ERROR".equalsIgnoreCase(event.level())) score += 0.20;

        if (event.statusCode() >= 500) score += 0.20;

        return Math.min(score, 1.0);
    }

    public long getObservedEvents() { return observedEvents; }
    public boolean isModelReady()   { return modelReady; }
}
