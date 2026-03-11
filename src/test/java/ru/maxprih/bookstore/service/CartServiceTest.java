package ru.maxprih.bookstore.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    @Mock
    private CartRepository cartRepository;

    @Mock
    private BookRepository bookRepository;

    @Mock
    private CustomerRepository customerRepository;

    @InjectMocks
    private CartService cartService;

    private Customer testCustomer() {
        return new Customer(1L, "kc-id-1", "Ivan", "ivan@example.com");
    }

    private Book testBook(Long id, BigDecimal price) {
        return new Book(id, "Book " + id, "Author", price);
    }

    private Cart testCartWithItems(Customer customer, List<CartItem> items) {
        var cart = new Cart(customer);
        cart.setId(1L);
        cart.setItems(new ArrayList<>(items));
        return cart;
    }

    @Test
    void getCart_returnsExistingCart() {
        var customer = testCustomer();
        var cart = testCartWithItems(customer, List.of());
        when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(cart));

        Cart result = cartService.getCart(1L);

        assertThat(result.getId()).isEqualTo(1L);
        verify(cartRepository, never()).save(any());
    }

    @Test
    void getCart_createsNewCartWhenNoneExists() {
        var customer = testCustomer();
        var newCart = new Cart(customer);
        newCart.setId(1L);
        when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.empty());
        when(cartRepository.save(any(Cart.class))).thenReturn(newCart);

        Cart result = cartService.getCart(1L);

        assertThat(result).isNotNull();
        verify(cartRepository).save(any(Cart.class));
    }

    @Test
    void getCart_throwsWhenCustomerNotFound() {
        when(customerRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cartService.getCart(99L))
                .isInstanceOf(CustomerNotFoundException.class);
    }

    @Test
    void addBookToCart_addsSuccessfully() {
        var customer = testCustomer();
        var book = testBook(10L, BigDecimal.valueOf(500));
        var cart = testCartWithItems(customer, List.of());
        when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));
        when(bookRepository.findById(10L)).thenReturn(Optional.of(book));
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(cart));
        when(cartRepository.save(any(Cart.class))).thenReturn(cart);

        Cart result = cartService.addBookToCart(1L, 10L);

        assertThat(result.getItems()).hasSize(1);
        assertThat(result.getItems().getFirst().getBook().getId()).isEqualTo(10L);
        verify(cartRepository).save(cart);
    }

    @Test
    void addBookToCart_throwsWhenCustomerNotFound() {
        when(customerRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cartService.addBookToCart(99L, 1L))
                .isInstanceOf(CustomerNotFoundException.class);
    }

    @Test
    void addBookToCart_throwsWhenBookNotFound() {
        var customer = testCustomer();
        when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));
        when(bookRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cartService.addBookToCart(1L, 99L))
                .isInstanceOf(BookNotFoundException.class);
    }

    @Test
    void addBookToCart_throwsWhenBookAlreadyInCart() {
        var customer = testCustomer();
        var book = testBook(10L, BigDecimal.valueOf(500));
        var existingItem = new CartItem();
        existingItem.setId(1L);
        existingItem.setBook(book);
        var cart = testCartWithItems(customer, List.of(existingItem));
        when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));
        when(bookRepository.findById(10L)).thenReturn(Optional.of(book));
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(cart));

        assertThatThrownBy(() -> cartService.addBookToCart(1L, 10L))
                .isInstanceOf(BookAlreadyInCartException.class);
    }

    @Test
    void removeBookFromCart_removesSuccessfully() {
        var customer = testCustomer();
        var book = testBook(10L, BigDecimal.valueOf(500));
        var item = new CartItem();
        item.setId(1L);
        item.setBook(book);
        var cart = testCartWithItems(customer, List.of(item));
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(cart));

        cartService.removeBookFromCart(1L, 10L);

        assertThat(cart.getItems()).isEmpty();
        verify(cartRepository).save(cart);
    }

    @Test
    void removeBookFromCart_throwsWhenBookNotInCart() {
        var customer = testCustomer();
        var cart = testCartWithItems(customer, List.of());
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(cart));

        assertThatThrownBy(() -> cartService.removeBookFromCart(1L, 99L))
                .isInstanceOf(BookNotInCartException.class);
    }

    @Test
    void removeBookFromCart_throwsWhenCartNotFound() {
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cartService.removeBookFromCart(1L, 10L))
                .isInstanceOf(CartNotFoundException.class);
    }

    @Test
    void clearCart_clearsSuccessfully() {
        var customer = testCustomer();
        var book = testBook(10L, BigDecimal.valueOf(500));
        var item = new CartItem();
        item.setId(1L);
        item.setBook(book);
        var cart = testCartWithItems(customer, List.of(item));
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(cart));

        cartService.clearCart(1L);

        assertThat(cart.getItems()).isEmpty();
        verify(cartRepository).save(cart);
    }

    @Test
    void clearCart_throwsWhenCartAlreadyEmpty() {
        var customer = testCustomer();
        var cart = testCartWithItems(customer, List.of());
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(cart));

        assertThatThrownBy(() -> cartService.clearCart(1L))
                .isInstanceOf(CartEmptyException.class);
    }

    @Test
    void getTotalPrice_returnsCorrectSum() {
        var customer = testCustomer();
        var book1 = testBook(1L, BigDecimal.valueOf(100));
        var book2 = testBook(2L, new BigDecimal("250.50"));
        var item1 = new CartItem();
        item1.setBook(book1);
        var item2 = new CartItem();
        item2.setBook(book2);
        var cart = testCartWithItems(customer, List.of(item1, item2));
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(cart));

        BigDecimal total = cartService.getTotalPrice(1L);

        assertThat(total).isEqualByComparingTo(new BigDecimal("350.50"));
    }

    @Test
    void getTotalPrice_returnsZeroForEmptyCart() {
        var customer = testCustomer();
        var cart = testCartWithItems(customer, List.of());
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(cart));

        BigDecimal total = cartService.getTotalPrice(1L);

        assertThat(total).isEqualByComparingTo(BigDecimal.ZERO);
    }
}
