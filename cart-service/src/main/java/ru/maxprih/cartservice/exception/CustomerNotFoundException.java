package ru.maxprih.cartservice.exception;

public class CustomerNotFoundException extends RuntimeException {

    public CustomerNotFoundException(Long id) {
        super("Customer not found with id: " + id);
    }

    public CustomerNotFoundException(String keycloakId) {
        super("Customer not found with keycloak id: " + keycloakId);
    }
}
