package ru.maxprih.bookstore.messaging;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import ru.maxprih.bookstore.config.RabbitMQConfig;
import ru.maxprih.bookstore.dto.BookEvent;
import ru.maxprih.bookstore.dto.BookEvent.EventType;

import java.math.BigDecimal;

import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class BookEventPublisherTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    @InjectMocks
    private BookEventPublisher publisher;

    @Test
    void publish_sendsCreatedEventWithCorrectRoutingKey() {
        var event = new BookEvent(1L, "Book", "Author", BigDecimal.valueOf(500), EventType.CREATED);

        publisher.publish(event);

        verify(rabbitTemplate).convertAndSend(RabbitMQConfig.EXCHANGE_NAME, "book.created", event);
    }

    @Test
    void publish_sendsUpdatedEventWithCorrectRoutingKey() {
        var event = new BookEvent(2L, "Updated", "Author", BigDecimal.valueOf(300), EventType.UPDATED);

        publisher.publish(event);

        verify(rabbitTemplate).convertAndSend(RabbitMQConfig.EXCHANGE_NAME, "book.updated", event);
    }

    @Test
    void publish_sendsDeletedEventWithCorrectRoutingKey() {
        var event = new BookEvent(3L, "Deleted", "Author", BigDecimal.valueOf(100), EventType.DELETED);

        publisher.publish(event);

        verify(rabbitTemplate).convertAndSend(RabbitMQConfig.EXCHANGE_NAME, "book.deleted", event);
    }
}
