package ru.maxprih.cartservice.messaging;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import ru.maxprih.cartservice.config.RabbitMQConfig;
import ru.maxprih.cartservice.dto.BookEvent;
import ru.maxprih.cartservice.service.BookCacheService;
import ru.maxprih.cartservice.service.CartService;

@Slf4j
@Component
@RequiredArgsConstructor
public class BookEventListener {

    private final CartService cartService;
    private final BookCacheService bookCacheService;

    @RabbitListener(queues = RabbitMQConfig.QUEUE_NAME)
    public void handleBookEvent(BookEvent event) {
        log.info("Received event [{}] for book id={}", event.eventType(), event.id());
        switch (event.eventType()) {
            case DELETED -> {
                log.info("Book id={} deleted, evicting cache and removing from all carts", event.id());
                bookCacheService.evict(event.id());
                cartService.removeBookFromAllCarts(event.id());
            }
            case UPDATED -> {
                log.info("Book id={} updated, evicting cache", event.id());
                bookCacheService.evict(event.id());
            }
            case CREATED -> log.info("Book id={} created: title='{}'", event.id(), event.title());
        }
    }
}
