package ru.maxprih.bookstore.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.maxprih.bookstore.dto.BookEvent;
import ru.maxprih.bookstore.dto.BookEvent.EventType;
import ru.maxprih.bookstore.dto.BookRequest;
import ru.maxprih.bookstore.dto.BookResponse;
import ru.maxprih.bookstore.exception.BookNotFoundException;
import ru.maxprih.bookstore.messaging.BookEventPublisher;
import ru.maxprih.bookstore.model.Book;
import ru.maxprih.bookstore.repository.BookRepository;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookServiceTest {

    @Mock
    private BookRepository bookRepository;

    @Mock
    private BookEventPublisher eventPublisher;

    @InjectMocks
    private BookService bookService;

    @Test
    void findAll_returnsAllBooks() {
        var books = List.of(
                new Book(1L, "Book One", "Author A", BigDecimal.valueOf(100)),
                new Book(2L, "Book Two", "Author B", BigDecimal.valueOf(200))
        );
        when(bookRepository.findAll()).thenReturn(books);

        List<Book> result = bookService.findAll();

        assertThat(result).hasSize(2);
        verify(bookRepository).findAll();
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void findAll_returnsEmptyList() {
        when(bookRepository.findAll()).thenReturn(Collections.emptyList());

        List<Book> result = bookService.findAll();

        assertThat(result).isEmpty();
    }

    @Test
    void findById_returnsBook() {
        var book = new Book(1L, "Book One", "Author A", BigDecimal.valueOf(100));
        when(bookRepository.findById(1L)).thenReturn(Optional.of(book));

        Book result = bookService.findById(1L);

        assertThat(result.getTitle()).isEqualTo("Book One");
        assertThat(result.getAuthor()).isEqualTo("Author A");
    }

    @Test
    void findById_throwsWhenNotFound() {
        when(bookRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookService.findById(99L))
                .isInstanceOf(BookNotFoundException.class)
                .hasMessageContaining("99");
    }

    @Test
    void searchByTitle_returnsMatchingBooks() {
        var books = List.of(
                new Book(1L, "Java Programming", "Author A", BigDecimal.valueOf(100))
        );
        when(bookRepository.findByTitleContainingIgnoreCase("java")).thenReturn(books);

        List<Book> result = bookService.searchByTitle("java");

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().getTitle()).isEqualTo("Java Programming");
    }

    @Test
    void searchByTitle_returnsEmptyWhenNoMatches() {
        when(bookRepository.findByTitleContainingIgnoreCase("xyz")).thenReturn(Collections.emptyList());

        List<Book> result = bookService.searchByTitle("xyz");

        assertThat(result).isEmpty();
    }

    @Test
    void create_savesAndPublishesCreatedEvent() {
        var request = new BookRequest("New Book", "New Author", BigDecimal.valueOf(300));
        var saved = new Book(1L, "New Book", "New Author", BigDecimal.valueOf(300));
        when(bookRepository.save(any(Book.class))).thenReturn(saved);

        Book result = bookService.create(request);

        assertThat(result.getId()).isEqualTo(1L);
        assertThat(result.getTitle()).isEqualTo("New Book");
        verify(bookRepository).save(any(Book.class));

        var captor = ArgumentCaptor.forClass(BookEvent.class);
        verify(eventPublisher).publish(captor.capture());
        BookEvent event = captor.getValue();
        assertThat(event.id()).isEqualTo(1L);
        assertThat(event.title()).isEqualTo("New Book");
        assertThat(event.eventType()).isEqualTo(EventType.CREATED);
    }

    @Test
    void update_updatesAndPublishesUpdatedEvent() {
        var existing = new Book(1L, "Old Title", "Old Author", BigDecimal.valueOf(100));
        var request = new BookRequest("New Title", "New Author", BigDecimal.valueOf(200));
        when(bookRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(bookRepository.save(any(Book.class))).thenReturn(existing);

        Book result = bookService.update(1L, request);

        assertThat(result.getTitle()).isEqualTo("New Title");
        assertThat(result.getAuthor()).isEqualTo("New Author");
        assertThat(result.getPrice()).isEqualByComparingTo(BigDecimal.valueOf(200));

        var captor = ArgumentCaptor.forClass(BookEvent.class);
        verify(eventPublisher).publish(captor.capture());
        BookEvent event = captor.getValue();
        assertThat(event.id()).isEqualTo(1L);
        assertThat(event.eventType()).isEqualTo(EventType.UPDATED);
    }

    @Test
    void update_throwsWhenNotFound() {
        when(bookRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookService.update(99L, new BookRequest("T", "A", BigDecimal.ONE)))
                .isInstanceOf(BookNotFoundException.class);
    }

    @Test
    void delete_deletesAndPublishesDeletedEvent() {
        var book = new Book(1L, "Book", "Author", BigDecimal.valueOf(100));
        when(bookRepository.findById(1L)).thenReturn(Optional.of(book));

        bookService.delete(1L);

        verify(bookRepository).delete(book);

        var captor = ArgumentCaptor.forClass(BookEvent.class);
        verify(eventPublisher).publish(captor.capture());
        BookEvent event = captor.getValue();
        assertThat(event.id()).isEqualTo(1L);
        assertThat(event.eventType()).isEqualTo(EventType.DELETED);
    }

    @Test
    void delete_throwsWhenNotFound() {
        when(bookRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookService.delete(99L))
                .isInstanceOf(BookNotFoundException.class);
    }

    @Test
    void findByIdsAsResponses_returnsDtoList() {
        var books = List.of(
                new Book(1L, "Book One", "Author A", BigDecimal.valueOf(100)),
                new Book(2L, "Book Two", "Author B", BigDecimal.valueOf(200))
        );
        when(bookRepository.findAllById(List.of(1L, 2L))).thenReturn(books);

        List<BookResponse> result = bookService.findByIdsAsResponses(List.of(1L, 2L));

        assertThat(result).hasSize(2);
        assertThat(result.get(0).title()).isEqualTo("Book One");
        assertThat(result.get(1).title()).isEqualTo("Book Two");
    }
}
