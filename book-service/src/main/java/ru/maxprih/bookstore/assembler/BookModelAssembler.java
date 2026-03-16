package ru.maxprih.bookstore.assembler;

import org.springframework.hateoas.CollectionModel;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.server.RepresentationModelAssembler;
import org.springframework.stereotype.Component;
import ru.maxprih.bookstore.controller.BookController;
import ru.maxprih.bookstore.dto.BookResponse;
import ru.maxprih.bookstore.model.Book;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

@Component
public class BookModelAssembler implements RepresentationModelAssembler<Book, EntityModel<BookResponse>> {

    @Override
    public EntityModel<BookResponse> toModel(Book book) {
        BookResponse response = new BookResponse(
                book.getId(),
                book.getTitle(),
                book.getAuthor(),
                book.getPrice()
        );
        return EntityModel.of(response,
                linkTo(methodOn(BookController.class).getBook(book.getId())).withSelfRel(),
                linkTo(methodOn(BookController.class).getAllBooks()).withRel("books")
        );
    }

    @Override
    public CollectionModel<EntityModel<BookResponse>> toCollectionModel(Iterable<? extends Book> books) {
        CollectionModel<EntityModel<BookResponse>> collection =
                RepresentationModelAssembler.super.toCollectionModel(books);
        collection.add(linkTo(methodOn(BookController.class).getAllBooks()).withSelfRel());
        return collection;
    }
}
