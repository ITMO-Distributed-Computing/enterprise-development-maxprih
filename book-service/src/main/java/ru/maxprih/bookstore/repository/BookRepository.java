package ru.maxprih.bookstore.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.maxprih.bookstore.model.Book;

import java.util.List;

public interface BookRepository extends JpaRepository<Book, Long> {

    List<Book> findByTitleContainingIgnoreCase(String keyword);
}
