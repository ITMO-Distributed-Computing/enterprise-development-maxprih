package ru.maxprih.cartservice.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.maxprih.cartservice.model.CartItem;

public interface CartItemRepository extends JpaRepository<CartItem, Long> {

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO cart_items (cart_id, book_id)
            VALUES (:cartId, :bookId)
            ON CONFLICT (cart_id, book_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("cartId") Long cartId, @Param("bookId") Long bookId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            DELETE FROM cart_items
            WHERE cart_id = :cartId AND book_id = :bookId
            """, nativeQuery = true)
    int deleteByCartIdAndBookId(@Param("cartId") Long cartId, @Param("bookId") Long bookId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "DELETE FROM cart_items WHERE cart_id = :cartId", nativeQuery = true)
    int deleteAllByCartId(@Param("cartId") Long cartId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "DELETE FROM cart_items WHERE book_id = :bookId", nativeQuery = true)
    int deleteByBookId(@Param("bookId") Long bookId);
}
