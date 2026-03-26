package ru.maxprih.cartservice.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.maxprih.cartservice.model.Customer;

import java.util.Optional;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

    Optional<Customer> findByKeycloakId(String keycloakId);
}
