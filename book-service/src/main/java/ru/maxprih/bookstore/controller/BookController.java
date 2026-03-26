package ru.maxprih.bookstore.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.hateoas.CollectionModel;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.maxprih.bookstore.assembler.BookModelAssembler;
import ru.maxprih.bookstore.dto.BookRequest;
import ru.maxprih.bookstore.dto.BookResponse;
import ru.maxprih.bookstore.service.BookService;

import java.util.List;

@RestController
@RequestMapping("/api/books")
@RequiredArgsConstructor
public class BookController {

    private final BookService bookService;
    private final BookModelAssembler assembler;

    @GetMapping
    public CollectionModel<EntityModel<BookResponse>> getAllBooks() {
        return assembler.toCollectionModel(bookService.findAll());
    }

    @GetMapping("/{id}")
    public EntityModel<BookResponse> getBook(@PathVariable Long id) {
        return assembler.toModel(bookService.findById(id));
    }

    @PostMapping
    public ResponseEntity<EntityModel<BookResponse>> createBook(@Valid @RequestBody BookRequest request) {
        EntityModel<BookResponse> model = assembler.toModel(bookService.create(request));
        return ResponseEntity.created(model.getRequiredLink(IanaLinkRelations.SELF).toUri()).body(model);
    }

    @PutMapping("/{id}")
    public EntityModel<BookResponse> updateBook(@PathVariable Long id, @Valid @RequestBody BookRequest request) {
        return assembler.toModel(bookService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteBook(@PathVariable Long id) {
        bookService.delete(id);
    }

    @GetMapping("/search")
    public CollectionModel<EntityModel<BookResponse>> searchBooks(@RequestParam String title) {
        return assembler.toCollectionModel(bookService.searchByTitle(title));
    }

    @GetMapping("/batch")
    public List<BookResponse> getBooksByIds(@RequestParam List<Long> ids) {
        return bookService.findByIdsAsResponses(ids);
    }
}
