package ru.maxprih.bookstore.exception;

public class BookAlreadyInCartException extends RuntimeException {

    public BookAlreadyInCartException(Long bookId) {
        super("Book with id " + bookId + " is already in the cart");
    }
}
