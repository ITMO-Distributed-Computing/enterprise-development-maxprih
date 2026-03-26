package ru.maxprih.cartservice.exception;

public class BookNotInCartException extends RuntimeException {

    public BookNotInCartException(Long bookId) {
        super("Book not in cart with id: " + bookId);
    }
}
