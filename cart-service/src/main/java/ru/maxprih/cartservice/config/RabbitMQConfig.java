package ru.maxprih.cartservice.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {

    public static final String EXCHANGE_NAME = "bookstore.events";
    public static final String QUEUE_NAME = "cart.book.events";
    public static final String DLQ_NAME = "cart.book.events.dlq";
    public static final String ROUTING_KEY = "book.#";
    public static final int DELIVERY_LIMIT = 3;

    @Bean
    public TopicExchange bookstoreExchange() {
        return new TopicExchange(EXCHANGE_NAME);
    }

    @Bean
    public Queue deadLetterQueue() {
        return QueueBuilder.durable(DLQ_NAME).quorum().withArgument("x-quorum-initial-group-size", 3).build();
    }

    @Bean
    public Queue bookEventsQueue() {
        return QueueBuilder.durable(QUEUE_NAME)
                .quorum()
                .withArgument("x-quorum-initial-group-size", 3)
                .deadLetterExchange("")
                .deadLetterRoutingKey(DLQ_NAME)
                .deliveryLimit(DELIVERY_LIMIT)
                .build();
    }

    @Bean
    public Binding bookEventsBinding(Queue bookEventsQueue, TopicExchange bookstoreExchange) {
        return BindingBuilder.bind(bookEventsQueue).to(bookstoreExchange).with(ROUTING_KEY);
    }

    @Bean
    public MessageConverter jackson2JsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}
