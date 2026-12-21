package io.github.codestring.aegisbugle.application.core.service;

import io.github.codestring.aegisbugle.adapter.out.mapper.AlertMapper;
import io.github.codestring.aegisbugle.application.core.BugleAlertException;
import io.github.codestring.aegisbugle.application.core.model.AlertEvent;
import io.github.codestring.aegisbugle.application.core.model.BrokerType;
import io.github.codestring.aegisbugle.application.core.model.BugleEvent;
import io.github.codestring.aegisbugle.application.port.in.BugleFailureAlertUseCase;
import io.github.codestring.aegisbugle.application.port.out.BuglePublisher;
import io.github.codestring.aegisbugle.config.BugleProperties;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;

@RequiredArgsConstructor
public class BugleAlertService implements BugleFailureAlertUseCase {

    private final BugleProperties properties;
    private final BuglePublisher buglePublisher;
    private final AlertMapper alertMapper;


    /**
     * Raises a failure alert for the given BugleEvent.
     * <p>
     * Validates the incoming event, maps it to an AlertEvent, enriches it with
     * service name and environment, generates a unique alertId, and publishes it
     * to the broker.
     * <p>
     * For Kafka and Pulsar the event's topic is the destination. For RabbitMQ the
     * destination is the exchange, resolved from the event's exchange, then its topic,
     * then {@code aegis.bugle.rabbitmq.default-exchange}; a routing key is required.
     *
     * @param event the failure event to process and publish
     * @throws BugleAlertException if validation fails or alertId generation is invalid
     */
    @Override
    public void raiseFailureAlert(BugleEvent event) throws BugleAlertException {
        validateEventMessage(event);

        AlertEvent alert = alertMapper.toAlertEvent(event);
        alert.setServiceName(properties.getServiceName());
        alert.setAlertId();
        if (properties.getEnvironment() != null) {
            alert.setEnvironment(properties.getEnvironment().name());
        }
        buglePublisher.sendAlert(alert, resolveDestination(event));
    }

    private void validateEventMessage(BugleEvent event) throws BugleAlertException {
        if (event == null) {
            throw new BugleAlertException("Event must not be null");
        } else if (empty(event.getErrorCode())) {
            throw new BugleAlertException("Invalid error code provided");
        } else if (empty(event.getErrorMessage())) {
            throw new BugleAlertException("Invalid error message provided");
        } else if (empty(event.getExceptionType())) {
            throw new BugleAlertException("Invalid exception type provided");
        } else if (event.getSeverity() == null) {
            throw new BugleAlertException("Invalid severity provided");
        }

        if (isRabbitMq()) {
            if (empty(event.getRoutingKey())) {
                throw new BugleAlertException("Invalid routing key provided");
            } else if (empty(resolveDestination(event))) {
                throw new BugleAlertException("Invalid exchange provided: set the event's exchange or topic, " +
                        "or configure aegis.bugle.rabbitmq.default-exchange");
            }
        } else if (empty(event.getTopic())) {
            throw new BugleAlertException("Invalid topic provided");
        }
    }

    private String resolveDestination(BugleEvent event) {
        if (!isRabbitMq()) {
            return event.getTopic();
        }
        if (!empty(event.getExchange())) {
            return event.getExchange();
        }
        if (!empty(event.getTopic())) {
            return event.getTopic();
        }
        return properties.getRabbitmq().getDefaultExchange();
    }

    private boolean isRabbitMq() {
        return BrokerType.RABBITMQ.equals(properties.getBrokerType());
    }

    private boolean empty(String value){
        return StringUtils.isBlank(value);
    }

}
