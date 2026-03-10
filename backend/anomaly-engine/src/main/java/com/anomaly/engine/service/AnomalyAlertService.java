package com.anomaly.engine.service;

import com.anomaly.common.AnomalyScore;
import com.anomaly.common.LogEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fires Slack and email alerts when anomalies are detected.
 *
 * Rate limiting: at most one alert per (service, severity) pair per 5 minutes.
 * This prevents alert storms during sustained outages, which would otherwise
 * flood on-call channels and cause alert fatigue.
 *
 * Alert routing:
 *   WARNING  (0.65–0.85) → Slack only
 *   CRITICAL (>0.85)     → Slack + Email
 */
@Slf4j
@Service
public class AnomalyAlertService {

    private static final DateTimeFormatter ALERT_FMT =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z")
            .withZone(ZoneId.systemDefault());

    @Value("${app.alert.slack-webhook-url:}")
    private String slackWebhookUrl;

    @Value("${app.alert.alert-recipients:ops-team@company.com}")
    private String alertRecipients;

    @Value("${app.alert.rate-limit-minutes:5}")
    private int rateLimitMinutes;

    @Value("${server.port:8082}")
    private int serverPort;

    private final JavaMailSender    mailSender;
    private final RestClient        httpClient;

    /**
     * Rate-limit tracker: key = "service:severity", value = last alert timestamp.
     * ConcurrentHashMap ensures thread-safe access from the parallel consumer threads.
     */
    private final ConcurrentHashMap<String, Long> lastAlertTime = new ConcurrentHashMap<>();

    public AnomalyAlertService(JavaMailSender mailSender) {
        this.mailSender = mailSender;
        this.httpClient = RestClient.create();
    }

    /**
     * Entry point: decides whether to fire an alert and which channels to use.
     */
    public void handleAnomaly(LogEvent event, AnomalyScore score) {
        String rateLimitKey = event.service() + ":" + score.severityLabel();

        if (!shouldAlert(rateLimitKey)) {
            log.debug("Rate-limited alert for key={}", rateLimitKey);
            return;
        }

        // Record alert time before firing to prevent races in high-volume scenarios
        lastAlertTime.put(rateLimitKey, System.currentTimeMillis());

        try {
            sendSlackAlert(event, score);
        } catch (Exception ex) {
            log.error("Slack alert failed for service={}: {}", event.service(), ex.getMessage());
        }

        if (score.isCritical()) {
            try {
                sendEmailAlert(event, score);
            } catch (Exception ex) {
                log.error("Email alert failed for service={}: {}", event.service(), ex.getMessage());
            }
        }
    }

    /**
     * Check if enough time has passed since the last alert for this key.
     */
    private boolean shouldAlert(String key) {
        Long last = lastAlertTime.get(key);
        if (last == null) return true;
        long elapsed = System.currentTimeMillis() - last;
        return elapsed >= (long) rateLimitMinutes * 60 * 1000;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Slack
    // ─────────────────────────────────────────────────────────────────────────

    private void sendSlackAlert(LogEvent event, AnomalyScore score) {
        if (slackWebhookUrl == null || slackWebhookUrl.isBlank()) {
            log.debug("Slack webhook not configured — skipping alert");
            return;
        }

        String emoji     = score.isCritical() ? "🔴" : "🟡";
        String severity  = score.severityLabel();
        String timestamp = ALERT_FMT.format(Instant.ofEpochMilli(event.timestamp()));
        String dashboardUrl = String.format(
            "http://localhost:5601/app/discover#/?_g=(time:(from:now-15m,to:now))");

        // Slack Block Kit payload for rich formatting
        String payload = String.format("""
            {
              "blocks": [
                {
                  "type": "header",
                  "text": { "type": "plain_text", "text": "%s Anomaly Detected: %s", "emoji": true }
                },
                {
                  "type": "section",
                  "fields": [
                    { "type": "mrkdwn", "text": "*Service:*\\n%s" },
                    { "type": "mrkdwn", "text": "*Severity:*\\n%s" },
                    { "type": "mrkdwn", "text": "*Score:*\\n%.3f" },
                    { "type": "mrkdwn", "text": "*Status Code:*\\n%d" },
                    { "type": "mrkdwn", "text": "*Response Time:*\\n%.0fms" },
                    { "type": "mrkdwn", "text": "*Timestamp:*\\n%s" }
                  ]
                },
                {
                  "type": "section",
                  "text": { "type": "mrkdwn", "text": "*Message:*\\n```%s```" }
                },
                {
                  "type": "actions",
                  "elements": [
                    {
                      "type": "button",
                      "text": { "type": "plain_text", "text": "View in Kibana" },
                      "url": "%s",
                      "style": "primary"
                    }
                  ]
                }
              ]
            }
            """,
            emoji, event.service(),
            event.service(), severity,
            score.score(), event.statusCode(),
            event.responseTimeMs(), timestamp,
            truncate(event.message(), 200),
            dashboardUrl
        );

        httpClient.post()
            .uri(slackWebhookUrl)
            .header("Content-Type", "application/json")
            .body(payload)
            .retrieve()
            .toBodilessEntity();

        log.info("Slack alert sent: service={} score={}", event.service(), score.score());
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Email
    // ─────────────────────────────────────────────────────────────────────────

    private void sendEmailAlert(LogEvent event, AnomalyScore score) {
        if (alertRecipients == null || alertRecipients.isBlank()) {
            log.debug("No email recipients configured — skipping email alert");
            return;
        }

        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(alertRecipients.split(","));
        message.setSubject(String.format(
            "[CRITICAL] Anomaly Detector: %s is exhibiting critical anomalous behaviour",
            event.service()));
        message.setText(buildEmailBody(event, score));

        mailSender.send(message);
        log.info("Email alert sent to {} for service={}", alertRecipients, event.service());
    }

    private String buildEmailBody(LogEvent event, AnomalyScore score) {
        return String.format("""
            CRITICAL ANOMALY DETECTED
            ═══════════════════════════════════════
            
            Service:       %s
            Host:          %s
            Anomaly Score: %.3f (%s)
            Log Level:     %s
            Status Code:   %d
            Response Time: %.0fms
            Timestamp:     %s
            
            Log Message:
            %s
            
            ───────────────────────────────────────
            View full details in Kibana:
            http://localhost:5601
            
            Anomaly Dashboard:
            http://localhost:3000
            
            This alert was rate-limited to at most once per %d minutes per service.
            To adjust thresholds, update ANOMALY_WARNING_THRESHOLD and ANOMALY_CRITICAL_THRESHOLD.
            ═══════════════════════════════════════
            Anomaly Detector — Real-time Log Analysis
            """,
            event.service(), event.host(),
            score.score(), score.severityLabel(),
            event.level(), event.statusCode(),
            event.responseTimeMs(),
            ALERT_FMT.format(Instant.ofEpochMilli(event.timestamp())),
            event.message(),
            rateLimitMinutes
        );
    }

    private String truncate(String s, int maxLen) {
        if (s == null)           return "";
        if (s.length() <= maxLen) return s;
        return s.substring(0, maxLen) + "…";
    }
}
