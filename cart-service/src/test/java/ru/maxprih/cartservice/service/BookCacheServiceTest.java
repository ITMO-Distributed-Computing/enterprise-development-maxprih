package ru.maxprih.cartservice.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import ru.maxprih.cartservice.client.BookServiceClient;
import ru.maxprih.cartservice.dto.BookDto;
import ru.maxprih.cartservice.exception.BookNotFoundException;
import ru.maxprih.cartservice.exception.BookServiceUnavailableException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookCacheServiceTest {

    @Mock
    private BookServiceClient bookServiceClient;

    @Mock
    private CacheManager cacheManager;

    @Mock
    private Cache cache;

    private BookCacheService bookCacheService;

    @BeforeEach
    void setUp() {
        bookCacheService = new BookCacheService(bookServiceClient, cacheManager);
    }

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
    void getBook_throwsWhenMissing() {
        when(bookServiceClient.getBook(9L)).thenReturn(null);

        assertThatThrownBy(() -> bookCacheService.getBook(9L))
                .isInstanceOf(BookNotFoundException.class);
    }

    @Test
    void evict_doesNotThrow() {
        assertThatCode(() -> bookCacheService.evict(1L)).doesNotThrowAnyException();
    }

    @Test
    void getBooks_loadsMissingBooksInOneBatchAndCachesThem() {
        var cached = new BookDto(1L, "Cached", "Author", BigDecimal.ONE);
        var loaded = new BookDto(2L, "Loaded", "Author", BigDecimal.TEN);
        when(cacheManager.getCache("books")).thenReturn(cache);
        when(cache.get(1L, BookDto.class)).thenReturn(cached);
        when(cache.get(2L, BookDto.class)).thenReturn(null);
        when(bookServiceClient.getBooksByIds(List.of(2L))).thenReturn(List.of(loaded));

        Map<Long, BookDto> result = bookCacheService.getBooks(List.of(1L, 2L));

        assertThat(result).containsEntry(1L, cached).containsEntry(2L, loaded);
        verify(cache).put(2L, loaded);
        verify(bookServiceClient).getBooksByIds(List.of(2L));
    }

    @Test
    void getBooks_readsFromServiceWhenCacheFails() {
        var loaded = new BookDto(1L, "Book", "Author", BigDecimal.ONE);
        when(cacheManager.getCache("books")).thenReturn(cache);
        when(cache.get(1L, BookDto.class)).thenThrow(new IllegalStateException("redis down"));
        when(bookServiceClient.getBooksByIds(List.of(1L))).thenReturn(List.of(loaded));

        Map<Long, BookDto> result = bookCacheService.getBooks(List.of(1L));

        assertThat(result).containsEntry(1L, loaded);
    }

    @Test
    void getBooks_returnsCachedBooksWhenServiceIsUnavailable() {
        var cached = new BookDto(1L, "Cached", "Author", BigDecimal.ONE);
        when(cacheManager.getCache("books")).thenReturn(cache);
        when(cache.get(1L, BookDto.class)).thenReturn(cached);
        when(cache.get(2L, BookDto.class)).thenReturn(null);
        when(bookServiceClient.getBooksByIds(List.of(2L))).thenThrow(new BookServiceUnavailableException());

        Map<Long, BookDto> result = bookCacheService.getBooks(List.of(1L, 2L));

        assertThat(result).containsOnlyKeys(1L);
    }
}
