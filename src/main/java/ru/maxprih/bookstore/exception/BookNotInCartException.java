package ru.maxprih.bookstore.exception;

public class BookNotInCartException extends RuntimeException {

    public BookNotInCartException(Long bookId) {
        super("Book with id " + bookId + " is not in the cart");
    }
}
