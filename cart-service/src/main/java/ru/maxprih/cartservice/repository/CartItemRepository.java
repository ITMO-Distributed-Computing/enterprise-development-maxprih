package ru.maxprih.cartservice.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ru.maxprih.cartservice.model.CartItem;

public interface CartItemRepository extends JpaRepository<CartItem, Long> {

    void deleteByBookId(Long bookId);
}
