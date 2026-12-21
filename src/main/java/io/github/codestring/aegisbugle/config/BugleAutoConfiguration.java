package io.github.codestring.aegisbugle.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.github.codestring.aegisbugle.adapter.out.KafkaPublisher;
import io.github.codestring.aegisbugle.adapter.out.NoOpPublisher;
import io.github.codestring.aegisbugle.adapter.out.PulsarPublisher;
import io.github.codestring.aegisbugle.adapter.out.RabbitMqPublisher;
import io.github.codestring.aegisbugle.adapter.out.mapper.AlertMapper;
import io.github.codestring.aegisbugle.adapter.out.mapper.AlertMapperImpl;
import io.github.codestring.aegisbugle.application.core.model.BrokerType;
import io.github.codestring.aegisbugle.application.core.service.BugleAlertService;
import io.github.codestring.aegisbugle.application.port.out.BuglePublisher;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.pulsar.client.api.PulsarClient;
import org.apache.pulsar.client.api.PulsarClientException;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Auto-configuration for Aegis Bugle.
 * <p>
 * Every broker client library is optional: an application only needs the one it uses
 * ({@code spring-kafka}, {@code spring-boot-starter-pulsar} or {@code spring-boot-starter-amqp}).
 * Each broker's beans live in their own nested configuration, guarded by a class-level
 * {@link ConditionalOnClass}, so classes of absent brokers are never loaded.
 * <p>
 * The broker clients created here use the {@code aegis.bugle.*} settings and are registered under
 * {@code bugle*} names as non-autowire candidates. They therefore never collide with, replace, or
 * get injected in place of the clients the application configures through {@code spring.kafka.*},
 * {@code spring.rabbitmq.*} or {@code spring.pulsar.*}. This configuration runs after Spring Boot's
 * own broker auto-configurations for the same reason.
 */
@Slf4j
@AutoConfiguration(afterName = {
        "org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration",
        "org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration",
        "org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration",
        "org.springframework.boot.autoconfigure.pulsar.PulsarAutoConfiguration"
})
@EnableConfigurationProperties(BugleProperties.class)
@ConditionalOnProperty(prefix = "aegis.bugle", name = "enabled", havingValue = "true", matchIfMissing = true)
public class BugleAutoConfiguration {

    @Bean
    public BugleAlertService alertService(BugleProperties properties, BuglePublisher buglePublisher, AlertMapper mapper) {
        log.info("Creating alert service with properties {}", properties);
        return new BugleAlertService(properties, buglePublisher, mapper);
    }

    /**
     * Fallback used only when no broker publisher was created. If a broker type is configured, its
     * publisher is missing because the broker's client library is not on the classpath: fail fast
     * instead of silently dropping every alert.
     */
    @Bean
    @ConditionalOnMissingBean(BuglePublisher.class)
    public NoOpPublisher noOpPublisher(BugleProperties properties) {
        BrokerType brokerType = properties.getBrokerType();
        if (brokerType != null) {
            throw new IllegalStateException(String.format(
                    "aegis.bugle.broker-type is %s but its client library is not on the classpath. Add %s to "
                            + "your dependencies, or remove aegis.bugle.broker-type to disable publishing.",
                    brokerType, requiredDependency(brokerType)));
        }
        log.warn("Aegis Bugle Starter is included but 'aegis.bugle.broker-type' is not set. No messages will be published.");
        return new NoOpPublisher();
    }

    @Bean
    @ConditionalOnMissingBean
    public ObjectMapper objectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mapper.findAndRegisterModules();
        return mapper;
    }

    @Bean
    @ConditionalOnMissingBean
    public AlertMapper alertMapper() {
        return new AlertMapperImpl();
    }

    private static String requiredDependency(BrokerType brokerType) {
        return switch (brokerType) {
            case KAFKA -> "org.springframework.kafka:spring-kafka";
            case PULSAR -> "org.springframework.boot:spring-boot-starter-pulsar";
            case RABBITMQ -> "org.springframework.boot:spring-boot-starter-amqp";
        };
    }

    @Configuration
    @ConditionalOnClass({KafkaTemplate.class, ProducerConfig.class})
    @ConditionalOnProperty(prefix = "aegis.bugle", name = "broker-type", havingValue = "kafka")
    static class KafkaPublisherConfiguration {

        @Bean(autowireCandidate = false)
        public ProducerFactory<String, String> bugleKafkaProducerFactory(BugleProperties properties) {
            Map<String, Object> configProps = new HashMap<>();
            configProps.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, properties.getKafka().getBootstrapServers());
            configProps.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, properties.getKafka().getKeySerializer());
            configProps.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, properties.getKafka().getValueSerializer());
            return new DefaultKafkaProducerFactory<>(configProps);
        }

        @Bean(autowireCandidate = false)
        public KafkaTemplate<String, String> bugleKafkaTemplate(BugleProperties properties) {
            return new KafkaTemplate<>(bugleKafkaProducerFactory(properties));
        }

        @Bean
        public KafkaPublisher kafkaPublisher(BugleProperties properties, ObjectMapper objectMapper) {
            log.info("Aegis Bugle Starter 'aegis.bugle.broker-type' is kafka. Message will be sent via kafka");
            return new KafkaPublisher(bugleKafkaTemplate(properties), objectMapper);
        }
    }

    @Configuration
    @ConditionalOnClass(name = {
            "org.apache.pulsar.client.api.PulsarClient",
            "org.apache.pulsar.shade.com.fasterxml.jackson.databind.ObjectMapper"
    })
    @ConditionalOnProperty(prefix = "aegis.bugle", name = "broker-type", havingValue = "pulsar")
    static class PulsarPublisherConfiguration {

        @Bean(autowireCandidate = false)
        public PulsarClient buglePulsarClient(BugleProperties properties) throws PulsarClientException {
            log.info("Creating Pulsar client with properties {}", properties.getPulsar());
            BugleProperties.Pulsar pulsar = properties.getPulsar();
            return PulsarClient.builder()
                    .serviceUrl(pulsar.getServiceUrl())
                    .operationTimeout(pulsar.getOperationTimeoutMs(), TimeUnit.MILLISECONDS)
                    .connectionTimeout(pulsar.getConnectionTimeoutMs(), TimeUnit.MILLISECONDS)
                    .keepAliveInterval(pulsar.getKeepAliveIntervalMs(), TimeUnit.MILLISECONDS)
                    .maxLookupRequests(pulsar.getMaxLookupRequestMs())
                    .lookupTimeout(pulsar.getLookupTimeout(), TimeUnit.MILLISECONDS)
                    .build();
        }

        @Bean
        public PulsarPublisher pulsarPublisher(BugleProperties properties) throws PulsarClientException {
            log.info("Aegis Bugle Starter 'aegis.bugle.broker-type' is pulsar. Message will be sent via pulsar");
            return new PulsarPublisher(buglePulsarClient(properties),
                    new org.apache.pulsar.shade.com.fasterxml.jackson.databind.ObjectMapper());
        }
    }

    @Configuration
    @ConditionalOnClass(RabbitTemplate.class)
    @ConditionalOnProperty(prefix = "aegis.bugle", name = "broker-type", havingValue = "rabbitmq")
    static class RabbitMqPublisherConfiguration {

        @Bean(autowireCandidate = false)
        public CachingConnectionFactory bugleRabbitConnectionFactory(BugleProperties properties) {
            log.info("Creating RabbitMQ connection factory with properties {}", properties.getRabbitmq());
            CachingConnectionFactory connectionFactory = new CachingConnectionFactory();

            BugleProperties.RabbitMq rabbitProps = properties.getRabbitmq();
            connectionFactory.setHost(rabbitProps.getHost());
            connectionFactory.setPort(rabbitProps.getPort());
            connectionFactory.setUsername(rabbitProps.getUsername());
            connectionFactory.setPassword(rabbitProps.getPassword());

            if (rabbitProps.getVirtualHost() != null) {
                connectionFactory.setVirtualHost(rabbitProps.getVirtualHost());
            }

            if (rabbitProps.getConnectionTimeoutMs() != 0) {
                connectionFactory.setConnectionTimeout(rabbitProps.getConnectionTimeoutMs());
            }

            return connectionFactory;
        }

        @Bean(autowireCandidate = false)
        public MessageConverter bugleRabbitMessageConverter(ObjectMapper objectMapper) {
            return new Jackson2JsonMessageConverter(objectMapper);
        }

        @Bean(autowireCandidate = false)
        public RabbitTemplate bugleRabbitTemplate(BugleProperties properties, ObjectMapper objectMapper) {
            log.info("Creating RabbitMQ template");
            RabbitTemplate rabbitTemplate = new RabbitTemplate(bugleRabbitConnectionFactory(properties));
            rabbitTemplate.setMessageConverter(bugleRabbitMessageConverter(objectMapper));
            return rabbitTemplate;
        }

        @Bean
        public RabbitMqPublisher rabbitMqPublisher(BugleProperties properties, ObjectMapper objectMapper) {
            log.info("Aegis Bugle Starter 'aegis.bugle.broker-type' is rabbitmq. Message will be sent via rabbitmq");
            return new RabbitMqPublisher(bugleRabbitTemplate(properties, objectMapper), properties, objectMapper);
        }
    }
}
