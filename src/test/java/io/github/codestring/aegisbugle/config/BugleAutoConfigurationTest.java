package io.github.codestring.aegisbugle.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.codestring.aegisbugle.adapter.out.KafkaPublisher;
import io.github.codestring.aegisbugle.adapter.out.NoOpPublisher;
import io.github.codestring.aegisbugle.adapter.out.PulsarPublisher;
import io.github.codestring.aegisbugle.adapter.out.RabbitMqPublisher;
import io.github.codestring.aegisbugle.adapter.out.mapper.AlertMapperImpl;
import io.github.codestring.aegisbugle.application.core.service.BugleAlertService;
import io.github.codestring.aegisbugle.application.port.out.BuglePublisher;
import org.apache.pulsar.client.api.PulsarClient;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration;
import org.springframework.boot.autoconfigure.pulsar.PulsarAutoConfiguration;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;

import static org.assertj.core.api.Assertions.assertThat;


class BugleAutoConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(BugleAutoConfiguration.class));

    @Test
    void shouldBeRegisteredForSpringBootAutoConfigurationDiscovery() {
        // Spring Boot only discovers auto-configurations listed in
        // META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports
        assertThat(ImportCandidates.load(AutoConfiguration.class, getClass().getClassLoader()))
                .contains(BugleAutoConfiguration.class.getName());
    }


    @Test
    void shouldNotLoadWhenDisabled() {
        contextRunner
                .withPropertyValues(
                        "aegis.bugle.enabled=false",
                        "aegis.bugle.broker-type=kafka"
                )
                .run(context -> {
                    assertThat(context).doesNotHaveBean(BugleAlertService.class);
                    assertThat(context).doesNotHaveBean(KafkaTemplate.class);
                    assertThat(context).doesNotHaveBean(RabbitTemplate.class);
                    assertThat(context).doesNotHaveBean(KafkaPublisher.class);
                    assertThat(context).doesNotHaveBean(RabbitMqPublisher.class);
                    assertThat(context).doesNotHaveBean(PulsarPublisher.class);
                });
    }

    @Test
    void shouldLoadNoOpPublisherWhenBrokerTypeNotSet() {
        contextRunner
                .withBean(AlertMapperImpl.class)
                .withPropertyValues("aegis.bugle.enabled=true",
                        "aegis.bugle.service-name=testApp")
                .run(context -> {

                    assertThat(context).hasSingleBean(NoOpPublisher.class);
                    assertThat(context).hasSingleBean(BuglePublisher.class);
                    assertThat(context).doesNotHaveBean(KafkaTemplate.class);
                    assertThat(context).doesNotHaveBean(RabbitTemplate.class);
                    assertThat(context).doesNotHaveBean(KafkaPublisher.class);
                    assertThat(context).doesNotHaveBean(RabbitMqPublisher.class);
                    assertThat(context).doesNotHaveBean(PulsarPublisher.class);
                });
    }

    @Test
    void shouldLoadKafkaBeansWhenBrokerTypeIsKafka() {
        contextRunner
                .withBean(AlertMapperImpl.class)
                .withPropertyValues(
                        "aegis.bugle.enabled=true",
                        "aegis.bugle.service-name=testApp",
                        "aegis.bugle.broker-type=kafka",
                        "aegis.bugle.kafka.bootstrap-servers=localhost:9092"
                )
                .run(context -> {
                    assertThat(context).hasSingleBean(ProducerFactory.class);
                    assertThat(context).hasSingleBean(KafkaTemplate.class);
                    assertThat(context).hasSingleBean(ObjectMapper.class);
                    assertThat(context).doesNotHaveBean(RabbitTemplate.class);
                    assertThat(context).doesNotHaveBean(PulsarClient.class);
                });
    }

    @Test
    void shouldLoadRabbitMQBeansWhenBrokerTypeIsRabbitMQ() {
        contextRunner
                .withBean(AlertMapperImpl.class)
                .withPropertyValues(
                        "aegis.bugle.enabled=true",
                        "aegis.bugle.broker-type=rabbitmq",
                        "aegis.bugle.service-name=testApp",
                        "aegis.bugle.rabbitmq.host=localhost",
                        "aegis.bugle.rabbitmq.port=5672",
                        "aegis.bugle.rabbitmq.username=guest",
                        "aegis.bugle.rabbitmq.password=guest"
                )
                .run(context -> {
                    assertThat(context).hasSingleBean(CachingConnectionFactory.class);
                    assertThat(context).hasSingleBean(RabbitTemplate.class);
                    assertThat(context).hasSingleBean(MessageConverter.class);
                    assertThat(context).hasSingleBean(ObjectMapper.class);
                    assertThat(context).doesNotHaveBean(KafkaTemplate.class);
                    assertThat(context).doesNotHaveBean(PulsarClient.class);
                });
    }

    @Test
    void shouldConfigureRabbitMQConnectionFactoryCorrectly() {
        contextRunner
                .withBean(AlertMapperImpl.class)
                .withPropertyValues(
                        "aegis.bugle.enabled=true",
                        "aegis.bugle.broker-type=rabbitmq",
                        "aegis.bugle.service-name=testApp",
                        "aegis.bugle.rabbitmq.host=test-host",
                        "aegis.bugle.rabbitmq.port=5673",
                        "aegis.bugle.rabbitmq.username=testuser",
                        "aegis.bugle.rabbitmq.password=testpass",
                        "aegis.bugle.rabbitmq.virtual-host=/test",
                        "aegis.bugle.rabbitmq.connection-timeout-ms=5000"
                )
                .run(context -> {
                    CachingConnectionFactory factory = context.getBean(CachingConnectionFactory.class);

                    assertThat(context).hasSingleBean(BuglePublisher.class);
                    assertThat(context).doesNotHaveBean(NoOpPublisher.class);
                    assertThat(factory.getHost()).isEqualTo("test-host");
                    assertThat(factory.getPort()).isEqualTo(5673);
                    assertThat(factory.getUsername()).isEqualTo("testuser");
                    assertThat(factory.getVirtualHost()).isEqualTo("/test");
                    assertThat(factory.getRabbitConnectionFactory().getConnectionTimeout()).isEqualTo(5000);
                });
    }

    @Test
    void shouldLoadBugleAlertServiceBean() {
        contextRunner
                .withBean(AlertMapperImpl.class)
                .withPropertyValues(
                        "aegis.bugle.enabled=true",
                        "aegis.bugle.broker-type=kafka",
                        "aegis.bugle.service-name=testApp"
                )
                .run(context -> {
                    assertThat(context).hasSingleBean(BugleAlertService.class);
                });
    }

    @Test
    void shouldLoadObjectMapperBean() {
        contextRunner
                .withBean(AlertMapperImpl.class)
                .withPropertyValues(
                        "aegis.bugle.enabled=true",
                        "aegis.bugle.service-name=testApp",
                        "aegis.bugle.broker-type=kafka"
                )
                .run(context -> {
                    assertThat(context).hasSingleBean(ObjectMapper.class);
                });
    }

    @Test
    void shouldNotLoadMultipleBrokerBeansSimultaneously() {
        contextRunner
                .withBean(AlertMapperImpl.class)
                .withPropertyValues(
                        "aegis.bugle.enabled=true",
                        "aegis.bugle.service-name=testApp",
                        "aegis.bugle.broker-type=kafka"
                )
                .run(context -> {
                    assertThat(context).hasSingleBean(KafkaPublisher.class);
                    assertThat(context).hasSingleBean(KafkaTemplate.class);
                    assertThat(context).doesNotHaveBean(RabbitTemplate.class);
                    assertThat(context).doesNotHaveBean(PulsarClient.class);
                    assertThat(context).doesNotHaveBean(NoOpPublisher.class);
                });
    }

    // --- Only one broker library on the classpath -------------------------------------------

    private static final FilteredClassLoader WITHOUT_KAFKA =
            new FilteredClassLoader("org.springframework.kafka.", "org.apache.kafka.");
    private static final FilteredClassLoader WITHOUT_PULSAR =
            new FilteredClassLoader("org.apache.pulsar.", "org.springframework.pulsar.");
    private static final FilteredClassLoader WITHOUT_RABBIT =
            new FilteredClassLoader("org.springframework.amqp.", "com.rabbitmq.");

    private static FilteredClassLoader onlyKafka() {
        return new FilteredClassLoader("org.apache.pulsar.", "org.springframework.pulsar.",
                "org.springframework.amqp.", "com.rabbitmq.");
    }

    private static FilteredClassLoader onlyRabbit() {
        return new FilteredClassLoader("org.springframework.kafka.", "org.apache.kafka.",
                "org.apache.pulsar.", "org.springframework.pulsar.");
    }

    private static FilteredClassLoader onlyPulsar() {
        return new FilteredClassLoader("org.springframework.kafka.", "org.apache.kafka.",
                "org.springframework.amqp.", "com.rabbitmq.");
    }

    @Test
    void shouldWorkWithOnlyKafkaOnClasspath() {
        contextRunner
                .withClassLoader(onlyKafka())
                .withPropertyValues("aegis.bugle.service-name=testApp", "aegis.bugle.broker-type=kafka")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(KafkaPublisher.class);
                    assertThat(context).hasSingleBean(BugleAlertService.class);
                });
    }

    @Test
    void shouldWorkWithOnlyRabbitMqOnClasspath() {
        contextRunner
                .withClassLoader(onlyRabbit())
                .withPropertyValues("aegis.bugle.service-name=testApp", "aegis.bugle.broker-type=rabbitmq")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(RabbitMqPublisher.class);
                    assertThat(context).hasSingleBean(BugleAlertService.class);
                });
    }

    @Test
    void shouldWorkWithOnlyPulsarOnClasspath() {
        contextRunner
                .withClassLoader(onlyPulsar())
                .withPropertyValues("aegis.bugle.service-name=testApp", "aegis.bugle.broker-type=pulsar")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(PulsarPublisher.class);
                    assertThat(context).hasSingleBean(BugleAlertService.class);
                });
    }

    @Test
    void shouldFailFastWhenConfiguredBrokerLibraryIsMissing() {
        contextRunner
                .withClassLoader(WITHOUT_KAFKA)
                .withPropertyValues("aegis.bugle.service-name=testApp", "aegis.bugle.broker-type=kafka")
                .run(context -> assertThat(context).getFailure()
                        .rootCause()
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("aegis.bugle.broker-type is KAFKA")
                        .hasMessageContaining("org.springframework.kafka:spring-kafka"));

        contextRunner
                .withClassLoader(WITHOUT_RABBIT)
                .withPropertyValues("aegis.bugle.service-name=testApp", "aegis.bugle.broker-type=rabbitmq")
                .run(context -> assertThat(context).getFailure()
                        .rootCause()
                        .hasMessageContaining("spring-boot-starter-amqp"));

        contextRunner
                .withClassLoader(WITHOUT_PULSAR)
                .withPropertyValues("aegis.bugle.service-name=testApp", "aegis.bugle.broker-type=pulsar")
                .run(context -> assertThat(context).getFailure()
                        .rootCause()
                        .hasMessageContaining("spring-boot-starter-pulsar"));
    }

    // --- Alongside Spring Boot's own broker auto-configuration -------------------------------

    @Test
    void shouldCoexistWithSpringBootKafkaAutoConfiguration() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(KafkaAutoConfiguration.class, BugleAutoConfiguration.class))
                .withPropertyValues("aegis.bugle.service-name=testApp", "aegis.bugle.broker-type=kafka")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(KafkaPublisher.class);
                    // The application's KafkaTemplate is still Spring Boot's, not Aegis Bugle's
                    assertThat(context.getBeanProvider(KafkaTemplate.class).getIfUnique())
                            .isSameAs(context.getBean("kafkaTemplate"));
                    assertThat(context).hasBean("bugleKafkaTemplate");
                });
    }

    @Test
    void shouldCoexistWithSpringBootRabbitAutoConfiguration() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(RabbitAutoConfiguration.class, BugleAutoConfiguration.class))
                .withPropertyValues("aegis.bugle.service-name=testApp", "aegis.bugle.broker-type=rabbitmq")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(RabbitMqPublisher.class);
                    // The application's RabbitTemplate and connection factory are still Spring Boot's
                    assertThat(context.getBeanProvider(RabbitTemplate.class).getIfUnique())
                            .isSameAs(context.getBean("rabbitTemplate"));
                    assertThat(context.getBeanProvider(CachingConnectionFactory.class).getIfUnique())
                            .isSameAs(context.getBean("rabbitConnectionFactory"));
                    assertThat(context).hasBean("bugleRabbitTemplate");
                });
    }

    @Test
    void shouldCoexistWithSpringBootPulsarAutoConfiguration() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(PulsarAutoConfiguration.class, BugleAutoConfiguration.class))
                .withPropertyValues("aegis.bugle.service-name=testApp", "aegis.bugle.broker-type=pulsar")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(PulsarPublisher.class);
                    // The application's PulsarClient is still Spring Boot's
                    assertThat(context.getBeanProvider(PulsarClient.class).getIfUnique())
                            .isSameAs(context.getBean("pulsarClient"));
                    assertThat(context).hasBean("buglePulsarClient");
                });
    }
}