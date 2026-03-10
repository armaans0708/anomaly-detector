package com.anomaly.common;

/**
 * Result of scoring a LogEvent through the Isolation Forest model.
 * Scores are normalized to [0.0, 1.0].
 *
 * Thresholds:
 *   < 0.65  — normal
 *   0.65–0.85 — anomaly (warning)
 *   > 0.85  — critical anomaly (immediate alert)
 */
public record AnomalyScore(
    String eventId,         // References LogEvent.id
    double score,           // Normalized anomaly score in [0, 1]
    boolean isFlagged,      // True if score >= 0.65
    boolean isCritical,     // True if score >= 0.85
    long scoredAt           // Unix epoch ms when scoring occurred
) {
    public static final double WARNING_THRESHOLD  = 0.65;
    public static final double CRITICAL_THRESHOLD = 0.85;

    public static AnomalyScore of(String eventId, double score) {
        return new AnomalyScore(
            eventId,
            score,
            score >= WARNING_THRESHOLD,
            score >= CRITICAL_THRESHOLD,
            System.currentTimeMillis()
        );
    }

    public String severityLabel() {
        if (isCritical) return "CRITICAL";
        if (isFlagged)  return "WARNING";
        return "NORMAL";
    }
}
