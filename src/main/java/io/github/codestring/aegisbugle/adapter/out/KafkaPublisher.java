package io.github.codestring.aegisbugle.adapter.out;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.codestring.aegisbugle.application.core.PublishException;
import io.github.codestring.aegisbugle.application.core.model.AlertEvent;
import io.github.codestring.aegisbugle.application.port.out.BuglePublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;

/**
 * KafkaPublisher publishes alert events to a Kafka topic using Spring's KafkaTemplate.
 * <p>
 * Responsibilities:
 * - Serializes events to JSON with the configured ObjectMapper before publishing.
 * - Logs publishing actions for observability.
 * <p>
 * Notes:
 * - The alertId is expected to be set by the caller (BugleAlertService assigns it).
 * - If serialization fails, a PublishException is thrown.
 *
 * @see io.github.codestring.aegisbugle.application.port.out.BuglePublisher
 * @see org.springframework.kafka.core.KafkaTemplate
 */

@RequiredArgsConstructor
@Slf4j
public class KafkaPublisher implements BuglePublisher {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    /**
     * Publishes an AlertEvent to the given Kafka topic as a JSON payload.
     *
     * @param event the alert event to publish
     * @param topic the Kafka topic to which the event is sent
     * @throws PublishException if the event cannot be serialized
     */
    @Override
    public void sendAlert(AlertEvent event, String topic) {
        log.info("Sending alert to topic {}", topic);
        kafkaTemplate.send(topic, toJson(event));
    }

    /**
     * Publishes a generic event to a Kafka topic as a JSON payload.
     *
     * @param event the event to publish
     * @param topic the Kafka topic to which the event is sent
     * @throws PublishException if the event cannot be serialized
     */
    @Override
    public <T> void sendAlert(T event, String topic) {
        log.info("Sending alert to topic with generics {}", topic);
        kafkaTemplate.send(topic, toJson(event));
    }

    private String toJson(Object event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new PublishException("Error serializing message for Kafka publication", e);
        }
    }
}
