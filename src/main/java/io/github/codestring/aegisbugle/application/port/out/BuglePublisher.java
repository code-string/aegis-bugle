package io.github.codestring.aegisbugle.application.port.out;

import io.github.codestring.aegisbugle.application.core.model.AlertEvent;

/**
 * Publishes events to the configured message broker.
 * <p>
 * The {@code topic} argument is the Kafka or Pulsar topic. For RabbitMQ it is the exchange;
 * when it is {@code null}, {@code aegis.bugle.rabbitmq.default-exchange} is used.
 */
public interface BuglePublisher {

    /**
     * Publishes a failure alert. For RabbitMQ the routing key is taken from {@link AlertEvent#getRoutingKey()}.
     */
    void sendAlert(AlertEvent event, String topic);

    /**
     * Publishes any event, serialized as JSON, to a topic.
     * <p>
     * RabbitMQ cannot publish without a routing key: use {@link #sendAlert(Object, String, String)} there.
     */
    <T> void sendAlert(T event, String topic);

    /**
     * Publishes any event, serialized as JSON, on every broker.
     * <p>
     * RabbitMQ publishes to the exchange {@code topic} with {@code routingKey}, which is required.
     * Kafka and Pulsar publish to {@code topic} and ignore {@code routingKey}, so the same call works
     * whichever broker is configured.
     *
     * @param event      the event to publish
     * @param topic      the Kafka/Pulsar topic, or the RabbitMQ exchange ({@code null} for the default exchange)
     * @param routingKey the RabbitMQ routing key; ignored by Kafka and Pulsar
     */
    default <T> void sendAlert(T event, String topic, String routingKey) {
        sendAlert(event, topic);
    }
}
