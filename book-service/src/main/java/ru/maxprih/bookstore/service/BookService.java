package ru.maxprih.bookstore.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.maxprih.bookstore.dto.BookEvent;
import ru.maxprih.bookstore.dto.BookEvent.EventType;
import ru.maxprih.bookstore.dto.BookRequest;
import ru.maxprih.bookstore.dto.BookResponse;
import ru.maxprih.bookstore.exception.BookNotFoundException;
import ru.maxprih.bookstore.messaging.BookEventPublisher;
import ru.maxprih.bookstore.model.Book;
import ru.maxprih.bookstore.repository.BookRepository;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BookService {

    private final BookRepository bookRepository;
    private final BookEventPublisher eventPublisher;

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
        eventPublisher.publish(toEvent(saved, EventType.CREATED));
        return saved;
    }

    @Transactional
    public Book update(Long id, BookRequest request) {
        Book book = findById(id);
        book.setTitle(request.title());
        book.setAuthor(request.author());
        book.setPrice(request.price());
        Book saved = bookRepository.save(book);
        eventPublisher.publish(toEvent(saved, EventType.UPDATED));
        return saved;
    }

    @Transactional
    public void delete(Long id) {
        Book book = findById(id);
        bookRepository.delete(book);
        eventPublisher.publish(toEvent(book, EventType.DELETED));
    }

    private BookEvent toEvent(Book book, EventType eventType) {
        return new BookEvent(book.getId(), book.getTitle(), book.getAuthor(), book.getPrice(), eventType);
    }
}
