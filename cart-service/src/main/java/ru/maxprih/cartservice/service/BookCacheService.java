package ru.maxprih.cartservice.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import ru.maxprih.cartservice.client.BookServiceClient;
import ru.maxprih.cartservice.dto.BookDto;
import ru.maxprih.cartservice.exception.BookNotFoundException;
import ru.maxprih.cartservice.exception.BookServiceUnavailableException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class BookCacheService {

    static final String CACHE = "books";

    private final BookServiceClient bookServiceClient;
    private final CacheManager cacheManager;

    @Cacheable(value = CACHE, key = "#bookId", unless = "#result == null")
    public BookDto getBook(Long bookId) {
        log.debug("Cache miss for book id={}, fetching from book-service", bookId);
        BookDto book = bookServiceClient.getBook(bookId);
        if (book == null) {
            throw new BookNotFoundException(bookId);
        }
        return book;
    }

    public Map<Long, BookDto> getBooks(List<Long> bookIds) {
        if (bookIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, BookDto> result = new LinkedHashMap<>();
        List<Long> missing = new ArrayList<>();
        Cache cache = cacheManager.getCache(CACHE);
        for (Long bookId : bookIds) {
            BookDto cached = read(cache, bookId);
            if (cached != null) {
                result.put(bookId, cached);
            } else {
                missing.add(bookId);
            }
        }
        if (missing.isEmpty()) {
            return result;
        }
        List<BookDto> loaded;
        try {
            loaded = bookServiceClient.getBooksByIds(missing);
        } catch (BookServiceUnavailableException e) {
            log.warn("book-service unavailable, returning cached books only");
            return result;
        }
        if (loaded == null) {
            return result;
        }
        for (BookDto book : loaded) {
            if (book != null && book.id() != null) {
                write(cache, book);
                result.put(book.id(), book);
            }
        }
        return result;
    }

    @CacheEvict(value = CACHE, key = "#bookId")
    public void evict(Long bookId) {
        log.info("Evicting cache for book id={}", bookId);
    }

    private BookDto read(Cache cache, Long bookId) {
        if (cache == null) {
            return null;
        }
        try {
            return cache.get(bookId, BookDto.class);
        } catch (RuntimeException e) {
            log.warn("Cache read failed for book id={}: {}", bookId, e.toString());
            return null;
        }
    }

    private void write(Cache cache, BookDto book) {
        if (cache == null) {
            return;
        }
        try {
            cache.put(book.id(), book);
        } catch (RuntimeException e) {
            log.warn("Cache write failed for book id={}: {}", book.id(), e.toString());
        }
    }
}
