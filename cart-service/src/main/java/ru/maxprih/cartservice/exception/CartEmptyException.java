package ru.maxprih.cartservice.exception;

public class CartEmptyException extends RuntimeException {

    public CartEmptyException(Long customerId) {
        super("Cart is empty for customer with id: " + customerId);
    }
}
