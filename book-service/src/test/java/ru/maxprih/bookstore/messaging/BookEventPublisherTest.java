package ru.maxprih.bookstore.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import ru.maxprih.bookstore.config.RabbitMQConfig;
import ru.maxprih.bookstore.dto.BookEvent;
import ru.maxprih.bookstore.dto.BookEvent.EventType;
import ru.maxprih.bookstore.model.OutboxEvent;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class BookEventPublisherTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private BookEventPublisher publisher;

    @BeforeEach
    void setUp() {
        publisher = new BookEventPublisher(rabbitTemplate, objectMapper);
    }

    @Test
    void publish_sendsCreatedEventWithCorrectRoutingKey() {
        confirmNextSend();
        publisher.publish(outboxEvent(EventType.CREATED));

        verify(rabbitTemplate).convertAndSend(
                eq(RabbitMQConfig.EXCHANGE_NAME),
                eq("book.created"),
                any(BookEvent.class),
                any(MessagePostProcessor.class),
                any(CorrelationData.class));
    }

    @Test
    void publish_sendsUpdatedEventWithCorrectRoutingKey() {
        confirmNextSend();
        publisher.publish(outboxEvent(EventType.UPDATED));

        verify(rabbitTemplate).convertAndSend(
                eq(RabbitMQConfig.EXCHANGE_NAME),
                eq("book.updated"),
                any(BookEvent.class),
                any(MessagePostProcessor.class),
                any(CorrelationData.class));
    }

    @Test
    void publish_sendsDeletedEventWithCorrectRoutingKey() {
        confirmNextSend();
        publisher.publish(outboxEvent(EventType.DELETED));

        verify(rabbitTemplate).convertAndSend(
                eq(RabbitMQConfig.EXCHANGE_NAME),
                eq("book.deleted"),
                any(BookEvent.class),
                any(MessagePostProcessor.class),
                any(CorrelationData.class));
    }

    @Test
    void publish_failsWhenBrokerNacks() {
        doAnswer(invocation -> {
            CorrelationData data = invocation.getArgument(4);
            data.getFuture().complete(new CorrelationData.Confirm(false, "nack"));
            return null;
        }).when(rabbitTemplate).convertAndSend(
                eq(RabbitMQConfig.EXCHANGE_NAME),
                eq("book.created"),
                any(BookEvent.class),
                any(MessagePostProcessor.class),
                any(CorrelationData.class));

        assertThatThrownBy(() -> publisher.publish(outboxEvent(EventType.CREATED)))
                .isInstanceOf(IllegalStateException.class);
    }

    private void confirmNextSend() {
        doAnswer(invocation -> {
            CorrelationData data = invocation.getArgument(4);
            data.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbitTemplate).convertAndSend(
                eq(RabbitMQConfig.EXCHANGE_NAME),
                ArgumentMatchers.anyString(),
                any(BookEvent.class),
                any(MessagePostProcessor.class),
                any(CorrelationData.class));
    }

    private OutboxEvent outboxEvent(EventType eventType) {
        try {
            OutboxEvent event = new OutboxEvent();
            event.setId(UUID.randomUUID());
            event.setEventType(eventType.name());
            event.setCreatedAt(Instant.now());
            event.setPayload(objectMapper.writeValueAsString(
                    new BookEvent(1L, "Book", "Author", BigDecimal.valueOf(500), eventType)));
            return event;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
