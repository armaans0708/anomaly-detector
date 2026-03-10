package com.anomaly.engine.config;

import com.anomaly.common.LogEvent;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.support.serializer.JsonDeserializer;

import java.util.HashMap;
import java.util.Map;

/**
 * Configures the Kafka batch consumer factory for the anomaly engine.
 *
 * Key settings:
 * - Batch mode enabled (batchListener = true)
 * - max.poll.records = 100 — process up to 100 messages per poll cycle
 * - Concurrency = 3 — 3 consumer threads, each owning 2 of the 6 partitions
 */
@Configuration
public class KafkaConsumerConfig {

    @Value("${spring.kafka.bootstrap-servers}")
    private String bootstrapServers;

    @Bean
    public ConsumerFactory<String, LogEvent> consumerFactory() {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,   bootstrapServers);
        props.put(ConsumerConfig.GROUP_ID_CONFIG,             "anomaly-engine");
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,    "latest");
        props.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG,     "100");
        props.put(ConsumerConfig.FETCH_MIN_BYTES_CONFIG,      "1024");
        props.put(ConsumerConfig.FETCH_MAX_WAIT_MS_CONFIG,    "500");
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG,   "true");

        JsonDeserializer<LogEvent> valueDeserializer = new JsonDeserializer<>(LogEvent.class);
        valueDeserializer.addTrustedPackages("com.anomaly.common");
        valueDeserializer.setUseTypeMapperForKey(false);

        return new DefaultKafkaConsumerFactory<>(
            props,
            new StringDeserializer(),
            valueDeserializer
        );
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, LogEvent> batchFactory() {
        ConcurrentKafkaListenerContainerFactory<String, LogEvent> factory =
            new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(consumerFactory());
        factory.setBatchListener(true);      // Enable batch mode
        factory.setConcurrency(3);           // 3 threads × 2 partitions each = 6 partitions
        return factory;
    }
}
