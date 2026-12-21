package io.github.codestring.aegisbugle.application.core.service;

import io.github.codestring.aegisbugle.adapter.out.mapper.AlertMapperImpl;
import io.github.codestring.aegisbugle.application.core.BugleAlertException;
import io.github.codestring.aegisbugle.application.core.model.AlertEvent;
import io.github.codestring.aegisbugle.application.core.model.AlertSeverity;
import io.github.codestring.aegisbugle.application.core.model.BrokerType;
import io.github.codestring.aegisbugle.application.core.model.BugleEvent;
import io.github.codestring.aegisbugle.application.core.model.Environment;
import io.github.codestring.aegisbugle.application.port.out.BuglePublisher;
import io.github.codestring.aegisbugle.config.BugleProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class BugleAlertServiceTest {

    @Mock
    private BuglePublisher publisher;

    @Captor
    private ArgumentCaptor<AlertEvent> alertCaptor;

    private BugleProperties properties;
    private BugleAlertService service;

    @BeforeEach
    void setUp() {
        properties = new BugleProperties();
        properties.setServiceName("order-service");
        properties.setEnvironment(Environment.DEV);
        service = new BugleAlertService(properties, publisher, new AlertMapperImpl());
    }

    private BugleEvent.BugleEventBuilder<?, ?> validEvent() {
        return BugleEvent.builder()
                .topic("failures")
                .errorCode("ERR_001")
                .errorMessage("Failed to process order")
                .exceptionType(IllegalStateException.class.getName())
                .severity(AlertSeverity.HIGH);
    }

    @ParameterizedTest
    @EnumSource(value = BrokerType.class, names = {"KAFKA", "PULSAR"})
    void shouldPublishValidEventToTopicForTopicBasedBrokers(BrokerType brokerType) throws Exception {
        properties.setBrokerType(brokerType);

        service.raiseFailureAlert(validEvent().build());

        verify(publisher).sendAlert(alertCaptor.capture(), eq("failures"));
        AlertEvent alert = alertCaptor.getValue();
        assertThat(alert.getServiceName()).isEqualTo("order-service");
        assertThat(alert.getEnvironment()).isEqualTo("DEV");
        assertThat(alert.getAlertId()).startsWith("alert-order-service-");
        assertThat(alert.getErrorCode()).isEqualTo("ERR_001");
        assertThat(alert.getSeverity()).isEqualTo(AlertSeverity.HIGH);
    }

    @Test
    void shouldRejectMissingTopicForKafka() {
        properties.setBrokerType(BrokerType.KAFKA);

        assertThatThrownBy(() -> service.raiseFailureAlert(validEvent().topic(" ").build()))
                .isInstanceOf(BugleAlertException.class)
                .hasMessageContaining("topic");
        verify(publisher, never()).sendAlert(any(AlertEvent.class), anyString());
    }

    @Test
    void shouldNotRequireExchangeOrRoutingKeyForKafka() throws Exception {
        properties.setBrokerType(BrokerType.KAFKA);

        service.raiseFailureAlert(validEvent().exchange(null).routingKey(null).build());

        verify(publisher).sendAlert(any(AlertEvent.class), eq("failures"));
    }

    @Test
    void shouldPublishRabbitMqEventToExchangeWithRoutingKey() throws Exception {
        properties.setBrokerType(BrokerType.RABBITMQ);

        service.raiseFailureAlert(validEvent().exchange("my.exchange").routingKey("my.key").build());

        verify(publisher).sendAlert(alertCaptor.capture(), eq("my.exchange"));
        assertThat(alertCaptor.getValue().getRoutingKey()).isEqualTo("my.key");
    }

    @Test
    void shouldFallBackToTopicThenDefaultExchangeForRabbitMq() throws Exception {
        properties.setBrokerType(BrokerType.RABBITMQ);
        properties.getRabbitmq().setDefaultExchange("default.exchange");

        service.raiseFailureAlert(validEvent().routingKey("my.key").build());
        verify(publisher).sendAlert(any(AlertEvent.class), eq("failures"));

        service.raiseFailureAlert(validEvent().topic(null).routingKey("my.key").build());
        verify(publisher).sendAlert(any(AlertEvent.class), eq("default.exchange"));
    }

    @Test
    void shouldRejectMissingRoutingKeyForRabbitMq() {
        properties.setBrokerType(BrokerType.RABBITMQ);

        assertThatThrownBy(() -> service.raiseFailureAlert(validEvent().exchange("my.exchange").build()))
                .isInstanceOf(BugleAlertException.class)
                .hasMessageContaining("routing key");
    }

    @Test
    void shouldRejectRabbitMqEventWithNoResolvableExchange() {
        properties.setBrokerType(BrokerType.RABBITMQ);

        assertThatThrownBy(() -> service.raiseFailureAlert(validEvent().topic(null).routingKey("my.key").build()))
                .isInstanceOf(BugleAlertException.class)
                .hasMessageContaining("exchange");
    }

    @Test
    void shouldRejectNullSeverityWithoutNullPointerException() {
        properties.setBrokerType(BrokerType.KAFKA);

        assertThatThrownBy(() -> service.raiseFailureAlert(validEvent().severity(null).build()))
                .isInstanceOf(BugleAlertException.class)
                .hasMessageContaining("severity");
    }

    @Test
    void shouldRejectMissingRequiredFields() {
        properties.setBrokerType(BrokerType.KAFKA);

        assertThatThrownBy(() -> service.raiseFailureAlert(null))
                .isInstanceOf(BugleAlertException.class);
        assertThatThrownBy(() -> service.raiseFailureAlert(validEvent().errorCode("").build()))
                .hasMessageContaining("error code");
        assertThatThrownBy(() -> service.raiseFailureAlert(validEvent().errorMessage(null).build()))
                .hasMessageContaining("error message");
        assertThatThrownBy(() -> service.raiseFailureAlert(validEvent().exceptionType(" ").build()))
                .hasMessageContaining("exception type");
    }
}
