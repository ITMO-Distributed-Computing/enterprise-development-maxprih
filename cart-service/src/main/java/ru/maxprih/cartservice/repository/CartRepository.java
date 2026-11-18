package ru.maxprih.cartservice.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Modifying;
import ru.maxprih.cartservice.model.Cart;

import java.util.Optional;

public interface CartRepository extends JpaRepository<Cart, Long> {

    @Query("""
            SELECT DISTINCT c FROM Cart c
            LEFT JOIN FETCH c.items
            WHERE c.customer.id = :customerId
            """)
    Optional<Cart> findByCustomerId(@Param("customerId") Long customerId);

    @Query("""
            SELECT DISTINCT c FROM Cart c
            LEFT JOIN FETCH c.items
            WHERE c.id = :id
            """)
    Optional<Cart> findWithItemsById(@Param("id") Long id);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO carts (customer_id)
            VALUES (:customerId)
            ON CONFLICT (customer_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("customerId") Long customerId);
}
