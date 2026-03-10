package com.anomaly.producer.config;

import com.anomaly.common.LogEvent;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;

/**
 * Kafka infrastructure configuration for the log-producer service.
 * Creates the raw-logs topic with 6 partitions to support parallel consumption
 * by multiple anomaly-engine instances.
 */
@Configuration
public class KafkaProducerConfig {

    @Value("${app.kafka.topic.raw-logs}")
    private String rawLogsTopic;

    /**
     * Declares the raw-logs topic. Spring Kafka will auto-create it if it doesn't exist.
     * 6 partitions allows horizontal scaling of the anomaly-engine consumer group.
     */
    @Bean
    public NewTopic rawLogsTopic() {
        return TopicBuilder.name(rawLogsTopic)
                .partitions(6)
                .replicas(1)   // Local dev — single broker, no replication
                .build();
    }
}
