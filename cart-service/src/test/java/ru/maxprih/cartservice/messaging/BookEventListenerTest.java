package ru.maxprih.cartservice.messaging;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.maxprih.cartservice.dto.BookEvent;
import ru.maxprih.cartservice.dto.BookEvent.EventType;
import ru.maxprih.cartservice.service.BookCacheService;
import ru.maxprih.cartservice.service.CartService;

import java.math.BigDecimal;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class BookEventListenerTest {

    @Mock
    private CartService cartService;

    @Mock
    private BookCacheService bookCacheService;

    @InjectMocks
    private BookEventListener listener;

    @Test
    void handleBookEvent_deletedEvent_evictsCacheAndRemovesFromCarts() {
        var event = new BookEvent(1L, "Book", "Author", BigDecimal.valueOf(500), EventType.DELETED);

        listener.handleBookEvent(event);

        verify(bookCacheService).evict(1L);
        verify(cartService).removeBookFromAllCarts(1L);
    }

    @Test
    void handleBookEvent_updatedEvent_evictsCache() {
        var event = new BookEvent(1L, "Book", "Author", BigDecimal.valueOf(500), EventType.UPDATED);

        listener.handleBookEvent(event);

        verify(bookCacheService).evict(1L);
        verifyNoInteractions(cartService);
    }

    @Test
    void handleBookEvent_createdEvent_noAction() {
        var event = new BookEvent(1L, "Book", "Author", BigDecimal.valueOf(500), EventType.CREATED);

        listener.handleBookEvent(event);

        verifyNoInteractions(bookCacheService);
        verifyNoInteractions(cartService);
    }
}
