package ru.maxprih.cartservice.exception;

public class BookServiceUnavailableException extends RuntimeException {

    public BookServiceUnavailableException() {
        super("Book service is unavailable");
    }

    public BookServiceUnavailableException(Throwable cause) {
        super("Book service is unavailable", cause);
    }
}
