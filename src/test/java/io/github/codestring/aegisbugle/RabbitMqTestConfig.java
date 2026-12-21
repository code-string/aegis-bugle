package io.github.codestring.aegisbugle;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.github.codestring.aegisbugle.adapter.out.mapper.AlertMapper;
import io.github.codestring.aegisbugle.adapter.out.mapper.AlertMapperImpl;
import io.github.codestring.aegisbugle.config.BugleProperties;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;


@TestConfiguration
public class RabbitMqTestConfig {

    @Bean
    @Primary
    public ObjectMapper testObjectMapper() {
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

    /**
     * The test's own connection to the broker, used to declare queues and read what was published.
     * Aegis Bugle's internal RabbitMQ beans are deliberately not injectable, just as in a real application.
     */
    @Bean
    public CachingConnectionFactory testConnectionFactory(BugleProperties properties) {
        BugleProperties.RabbitMq rabbit = properties.getRabbitmq();
        CachingConnectionFactory connectionFactory = new CachingConnectionFactory(rabbit.getHost(), rabbit.getPort());
        connectionFactory.setUsername(rabbit.getUsername());
        connectionFactory.setPassword(rabbit.getPassword());
        return connectionFactory;
    }

    @Bean
    public RabbitTemplate testRabbitTemplate(ConnectionFactory connectionFactory) {
        return new RabbitTemplate(connectionFactory);
    }

    @Bean
    public RabbitAdmin rabbitAdmin(ConnectionFactory connectionFactory) {
        return new RabbitAdmin(connectionFactory);
    }
}
