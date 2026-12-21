package io.github.codestring.aegisbugle.adapter.out;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.codestring.aegisbugle.application.core.PublishException;
import io.github.codestring.aegisbugle.application.core.model.AlertEvent;
import io.github.codestring.aegisbugle.application.core.model.FailureMessage;
import io.github.codestring.aegisbugle.application.port.out.BuglePublisher;
import io.github.codestring.aegisbugle.config.BugleProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.nio.charset.StandardCharsets;


/**
 * RabbitMqPublisher publishes events to RabbitMQ using Spring's RabbitTemplate.
 * <p>
 * Responsibilities:
 * - Requires a routing key, resolves the exchange, and publishes the event as a JSON message
 *   (content type {@code application/json}).
 * - Logs publishing lifecycle and handles AMQP/serialization errors by throwing PublishException.
 * - Publishes failure details to a configured failure destination when enabled via BugleProperties.
 * <p>
 * Methods:
 * - sendAlert(AlertEvent, String topic): Publishes an alert using the event's routing key.
 * - sendAlert(T, String topic, String routingKey): Publishes any event with the given routing key.
 * - sendAlert(T, String topic): Only for AlertEvent payloads; other payloads need a routing key.
 * - publishFailure(String originalDestination, AlertEvent message, Throwable error): Sends a FailureMessage with error context.
 * - getExchange(AlertEvent, String topic): Resolves exchange using provided topic or configured default.
 */

@Slf4j
@RequiredArgsConstructor
public class RabbitMqPublisher implements BuglePublisher {

    private final RabbitTemplate rabbitTemplate;
    private final BugleProperties properties;
    private final ObjectMapper objectMapper;

    @Override
    public void sendAlert(AlertEvent event, String topic) {
        String routingKey = event.getRoutingKey();
        if (StringUtils.isBlank(routingKey)) {
            throw new PublishException("Routing key is required");
        }
        String exchange = getExchange(event, topic);

        // The routing key is transport metadata, not part of the published payload.
        event.setRoutingKey(null);
        try {
            publish(exchange, routingKey, event);
        } finally {
            event.setRoutingKey(routingKey);
        }
    }

    /**
     * Publishes any event as JSON to the given exchange with the given routing key.
     *
     * @param event      the event to publish
     * @param topic      the exchange; {@code null} uses {@code aegis.bugle.rabbitmq.default-exchange}
     * @param routingKey the routing key; required
     * @throws PublishException if the routing key is missing, or serialization or publishing fails
     */
    @Override
    public <T> void sendAlert(T event, String topic, String routingKey) {
        if (StringUtils.isBlank(routingKey)) {
            throw new PublishException("Routing key is required");
        }
        publish(resolveExchange(topic), routingKey, event);
    }

    /**
     * RabbitMQ cannot publish without a routing key. An {@link AlertEvent} carries its own, so it is
     * published as usual; any other payload must use {@link #sendAlert(Object, String, String)}.
     *
     * @throws UnsupportedOperationException if the event is not an AlertEvent
     */
    @Override
    public <T> void sendAlert(T event, String topic) {
        if (event instanceof AlertEvent alertEvent) {
            sendAlert(alertEvent, topic);
            return;
        }
        throw new UnsupportedOperationException("RabbitMQ requires a routing key to publish. "
                + "Use sendAlert(event, exchange, routingKey) instead.");
    }

    private void publish(String exchange, String routingKey, Object payload) {
        try {
            String messageJson = objectMapper.writeValueAsString(payload);
            log.debug("Publishing message to RabbitMQ - Exchange: {}, Routing Key: {}, message: {}",
                    exchange, routingKey, messageJson);

            // Send the JSON bytes as-is: passing the String through the template's JSON message
            // converter would encode it a second time, as a JSON string literal.
            rabbitTemplate.send(exchange, routingKey, toJsonMessage(messageJson));

            log.info("Successfully published message to RabbitMQ - Exchange: {}, Routing Key: {}",
                    exchange, routingKey);
        } catch (AmqpException e) {
            log.error("Failed to publish message to RabbitMQ - Exchange: {}, Routing Key: {}",
                    exchange, routingKey, e);
            throw new PublishException("Failed to publish message to RabbitMQ", e);
        } catch (JsonProcessingException e) {
            log.error("Error serializing message for RabbitMQ publication", e);
            throw new PublishException("Error serializing message", e);
        }
    }

    private static Message toJsonMessage(String json) {
        return MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setContentEncoding(StandardCharsets.UTF_8.name())
                .build();
    }

    public void publishFailure(String originalDestination, AlertEvent message, Throwable error) {
        if (!properties.getFailure().isEnabled()) {
            log.warn("Failure handling is disabled. Skipping failure message publication.");
            return;
        }

        try {
            String failureDestination = properties.getFailure().getDestination();

            FailureMessage failureMessage = FailureMessage.builder()
                    .originalDestination(originalDestination)
                    .message(message)
                    .errorMessage(error.getMessage())
                    .errorClass(error.getClass().getName())
                    .timestamp(System.currentTimeMillis())
                    .build();

            log.debug("Publishing failure message to RabbitMQ - Queue: {}", failureDestination);

            String messageJson = objectMapper.writeValueAsString(failureMessage);

            // Publish to failure queue/exchange
            String exchange = getExchange(message, originalDestination);
            rabbitTemplate.send(exchange, failureDestination, toJsonMessage(messageJson));

            log.info("Successfully published failure message to RabbitMQ - Queue: {}",
                    failureDestination);

        } catch (Exception e) {
            log.error("Failed to publish failure message to RabbitMQ", e);
            // Don't throw exception here to avoid cascading failures
        }
    }

    public String getExchange(AlertEvent event, String topic) {
        return resolveExchange(topic);
    }

    private String resolveExchange(String topic) {
        String defaultExchange = properties.getRabbitmq().getDefaultExchange();
        log.debug("RabbitMQ default exchange is {}", defaultExchange);
        return topic != null ? topic : defaultExchange;
    }
}
