package ru.maxprih.cartservice.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.maxprih.cartservice.client.BookServiceClient;
import ru.maxprih.cartservice.dto.BookDto;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookCacheServiceTest {

    @Mock
    private BookServiceClient bookServiceClient;

    @InjectMocks
    private BookCacheService bookCacheService;

    @Test
    void getBook_delegatesToFeignClient() {
        var book = new BookDto(1L, "Book", "Author", BigDecimal.valueOf(500));
        when(bookServiceClient.getBook(1L)).thenReturn(book);

        BookDto result = bookCacheService.getBook(1L);

        assertThat(result.id()).isEqualTo(1L);
        assertThat(result.title()).isEqualTo("Book");
        verify(bookServiceClient).getBook(1L);
    }

    @Test
    void evict_doesNotThrow() {
        assertThatCode(() -> bookCacheService.evict(1L)).doesNotThrowAnyException();
    }
}
