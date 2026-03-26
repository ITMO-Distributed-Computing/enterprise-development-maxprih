package ru.maxprih.cartservice.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.maxprih.cartservice.model.Cart;

import java.util.Optional;

public interface CartRepository extends JpaRepository<Cart, Long> {

    Optional<Cart> findByCustomerId(Long customerId);
}
