package ru.maxprih.cartservice.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import ru.maxprih.cartservice.dto.BookDto;
import ru.maxprih.cartservice.exception.BookServiceUnavailableException;

import java.util.List;

@Slf4j
@Component
public class BookServiceClientFallback implements BookServiceClient {

    @Override
    public BookDto getBook(Long id) {
        log.warn("book-service fallback for book id={}", id);
        throw new BookServiceUnavailableException();
    }

    @Override
    public List<BookDto> getBooksByIds(List<Long> ids) {
        log.warn("book-service fallback for batch of {} books", ids.size());
        throw new BookServiceUnavailableException();
    }
}
