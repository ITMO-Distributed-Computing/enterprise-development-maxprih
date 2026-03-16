package ru.maxprih.cartservice.exception;

public class BookAlreadyInCartException extends RuntimeException {

    public BookAlreadyInCartException(Long bookId) {
        super("Book already in cart with id: " + bookId);
    }
}
