package ru.maxprih.bookstore.messaging;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import ru.maxprih.bookstore.config.RabbitMQConfig;
import ru.maxprih.bookstore.dto.BookEvent;

@Slf4j
@Component
@RequiredArgsConstructor
public class BookEventPublisher {

    private final RabbitTemplate rabbitTemplate;

    public void publish(BookEvent event) {
        String routingKey = "book." + event.eventType().name().toLowerCase();
        log.info("Publishing event [{}] for book id={}", routingKey, event.id());
        rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE_NAME, routingKey, event);
    }
}
