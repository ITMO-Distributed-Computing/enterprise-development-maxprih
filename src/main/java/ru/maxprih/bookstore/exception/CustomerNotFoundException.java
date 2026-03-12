package ru.maxprih.bookstore.exception;

public class CustomerNotFoundException extends RuntimeException {

    public CustomerNotFoundException(Long id) {
        super("Customer not found with id: " + id);
    }

    public CustomerNotFoundException(String keycloakId) {
        super("Customer not found with keycloakId: " + keycloakId);
    }
}
