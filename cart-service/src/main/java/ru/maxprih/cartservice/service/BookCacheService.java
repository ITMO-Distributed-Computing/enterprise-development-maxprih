package ru.maxprih.cartservice.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import ru.maxprih.cartservice.client.BookServiceClient;
import ru.maxprih.cartservice.dto.BookDto;

@Slf4j
@Service
@RequiredArgsConstructor
public class BookCacheService {

    private final BookServiceClient bookServiceClient;

    @Cacheable(value = "books", key = "#bookId")
    public BookDto getBook(Long bookId) {
        log.debug("Cache miss for book id={}, fetching from book-service", bookId);
        return bookServiceClient.getBook(bookId);
    }

    @CacheEvict(value = "books", key = "#bookId")
    public void evict(Long bookId) {
        log.info("Evicting cache for book id={}", bookId);
    }
}
