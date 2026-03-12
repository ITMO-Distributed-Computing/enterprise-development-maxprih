package ru.maxprih.bookstore.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.maxprih.bookstore.model.CartItem;

public interface CartItemRepository extends JpaRepository<CartItem, Long> {
}
