package ru.maxprih.bookstore.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.maxprih.bookstore.exception.BookAlreadyInCartException;
import ru.maxprih.bookstore.exception.BookNotInCartException;
import ru.maxprih.bookstore.exception.BookNotFoundException;
import ru.maxprih.bookstore.exception.CartEmptyException;
import ru.maxprih.bookstore.exception.CartNotFoundException;
import ru.maxprih.bookstore.exception.CustomerNotFoundException;
import ru.maxprih.bookstore.model.Book;
import ru.maxprih.bookstore.model.Cart;
import ru.maxprih.bookstore.model.CartItem;
import ru.maxprih.bookstore.model.Customer;
import ru.maxprih.bookstore.repository.BookRepository;
import ru.maxprih.bookstore.repository.CartRepository;
import ru.maxprih.bookstore.repository.CustomerRepository;

import java.math.BigDecimal;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CartService {

    private final CartRepository cartRepository;
    private final BookRepository bookRepository;
    private final CustomerRepository customerRepository;

    @Transactional
    public Cart getCart(Long customerId) {
        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> new CustomerNotFoundException(customerId));
        return cartRepository.findByCustomerId(customerId)
                .orElseGet(() -> cartRepository.save(new Cart(customer)));
    }

    @Transactional
    public Cart addBookToCart(Long customerId, Long bookId) {
        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> new CustomerNotFoundException(customerId));
        Book book = bookRepository.findById(bookId)
                .orElseThrow(() -> new BookNotFoundException(bookId));

        Cart cart = cartRepository.findByCustomerId(customerId)
                .orElseGet(() -> cartRepository.save(new Cart(customer)));

        boolean alreadyInCart = cart.getItems().stream()
                .anyMatch(item -> item.getBook().getId().equals(bookId));
        if (alreadyInCart) {
            throw new BookAlreadyInCartException(bookId);
        }

        cart.getItems().add(new CartItem(cart, book));
        return cartRepository.save(cart);
    }

    @Transactional
    public void removeBookFromCart(Long customerId, Long bookId) {
        Cart cart = cartRepository.findByCustomerId(customerId)
                .orElseThrow(() -> new CartNotFoundException(customerId));

        CartItem itemToRemove = cart.getItems().stream()
                .filter(item -> item.getBook().getId().equals(bookId))
                .findFirst()
                .orElseThrow(() -> new BookNotInCartException(bookId));

        cart.getItems().remove(itemToRemove);
        cartRepository.save(cart);
    }

    @Transactional
    public void clearCart(Long customerId) {
        Cart cart = cartRepository.findByCustomerId(customerId)
                .orElseThrow(() -> new CartNotFoundException(customerId));

        if (cart.getItems().isEmpty()) {
            throw new CartEmptyException(customerId);
        }

        cart.getItems().clear();
        cartRepository.save(cart);
    }

    public BigDecimal getTotalPrice(Long customerId) {
        Cart cart = cartRepository.findByCustomerId(customerId)
                .orElseThrow(() -> new CartNotFoundException(customerId));

        return cart.getItems().stream()
                .map(item -> item.getBook().getPrice())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
