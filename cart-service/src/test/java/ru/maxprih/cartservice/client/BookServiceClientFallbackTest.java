package ru.maxprih.cartservice.client;

import org.junit.jupiter.api.Test;
import ru.maxprih.cartservice.exception.BookServiceUnavailableException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookServiceClientFallbackTest {

    private final BookServiceClientFallback fallback = new BookServiceClientFallback();

    @Test
    void getBook_throwsUnavailable() {
        assertThatThrownBy(() -> fallback.getBook(1L))
                .isInstanceOf(BookServiceUnavailableException.class);
    }

    @Test
    void getBooksByIds_throwsUnavailable() {
        assertThatThrownBy(() -> fallback.getBooksByIds(List.of(1L, 2L)))
                .isInstanceOf(BookServiceUnavailableException.class);
    }
}
