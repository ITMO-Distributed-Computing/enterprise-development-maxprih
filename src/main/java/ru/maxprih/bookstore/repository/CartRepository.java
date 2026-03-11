package ru.maxprih.bookstore.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.maxprih.bookstore.model.Cart;

import java.util.Optional;

public interface CartRepository extends JpaRepository<Cart, Long> {

    Optional<Cart> findByCustomerId(Long customerId);
}
