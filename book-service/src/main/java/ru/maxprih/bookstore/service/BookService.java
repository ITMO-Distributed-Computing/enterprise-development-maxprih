package ru.maxprih.bookstore.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.maxprih.bookstore.dto.BookEvent;
import ru.maxprih.bookstore.dto.BookEvent.EventType;
import ru.maxprih.bookstore.dto.BookRequest;
import ru.maxprih.bookstore.dto.BookResponse;
import ru.maxprih.bookstore.exception.BookNotFoundException;
import ru.maxprih.bookstore.model.Book;
import ru.maxprih.bookstore.model.OutboxEvent;
import ru.maxprih.bookstore.repository.BookRepository;
import ru.maxprih.bookstore.repository.OutboxEventRepository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BookService {

    private final BookRepository bookRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    public List<Book> findAll() {
        return bookRepository.findAll();
    }

    public Book findById(Long id) {
        return bookRepository.findById(id)
                .orElseThrow(() -> new BookNotFoundException(id));
    }

    public List<Book> searchByTitle(String keyword) {
        return bookRepository.findByTitleContainingIgnoreCase(keyword);
    }

    public List<BookResponse> findByIdsAsResponses(List<Long> ids) {
        return bookRepository.findAllById(ids).stream()
                .map(b -> new BookResponse(b.getId(), b.getTitle(), b.getAuthor(), b.getPrice()))
                .toList();
    }

    @Transactional
    public Book create(BookRequest request) {
        Book book = new Book();
        book.setTitle(request.title());
        book.setAuthor(request.author());
        book.setPrice(request.price());
        Book saved = bookRepository.save(book);
        saveOutbox(saved, EventType.CREATED);
        return saved;
    }

    @Transactional
    public Book update(Long id, BookRequest request) {
        Book book = findById(id);
        book.setTitle(request.title());
        book.setAuthor(request.author());
        book.setPrice(request.price());
        Book saved = bookRepository.save(book);
        saveOutbox(saved, EventType.UPDATED);
        return saved;
    }

    @Transactional
    public void delete(Long id) {
        Book book = findById(id);
        bookRepository.delete(book);
        saveOutbox(book, EventType.DELETED);
    }

    private void saveOutbox(Book book, EventType eventType) {
        OutboxEvent outboxEvent = new OutboxEvent();
        outboxEvent.setId(UUID.randomUUID());
        outboxEvent.setEventType(eventType.name());
        outboxEvent.setPayload(writePayload(book, eventType));
        outboxEvent.setCreatedAt(Instant.now());
        outboxEventRepository.save(outboxEvent);
    }

    private String writePayload(Book book, EventType eventType) {
        try {
            return objectMapper.writeValueAsString(
                    new BookEvent(book.getId(), book.getTitle(), book.getAuthor(), book.getPrice(), eventType));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize book event", e);
        }
    }
}
