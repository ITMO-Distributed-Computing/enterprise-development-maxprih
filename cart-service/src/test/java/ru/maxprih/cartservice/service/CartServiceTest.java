package ru.maxprih.cartservice.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.maxprih.cartservice.dto.BookDto;
import ru.maxprih.cartservice.dto.CartResponse;
import ru.maxprih.cartservice.dto.UserInfo;
import ru.maxprih.cartservice.exception.BookAlreadyInCartException;
import ru.maxprih.cartservice.exception.BookNotFoundException;
import ru.maxprih.cartservice.exception.BookNotInCartException;
import ru.maxprih.cartservice.exception.BookServiceUnavailableException;
import ru.maxprih.cartservice.exception.CartEmptyException;
import ru.maxprih.cartservice.exception.CartNotFoundException;
import ru.maxprih.cartservice.model.Cart;
import ru.maxprih.cartservice.model.CartItem;
import ru.maxprih.cartservice.model.Customer;
import ru.maxprih.cartservice.repository.CartItemRepository;
import ru.maxprih.cartservice.repository.CartRepository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    @Mock
    private CartRepository cartRepository;

    @Mock
    private CartItemRepository cartItemRepository;

    @Mock
    private CustomerService customerService;

    @Mock
    private BookCacheService bookCacheService;

    @InjectMocks
    private CartService cartService;

    private final UserInfo userInfo = new UserInfo("kc-id-1", "Ivan", "ivan@example.com");

    private Customer testCustomer() {
        return new Customer(1L, "kc-id-1", "Ivan", "ivan@example.com");
    }

    private Cart testCartWithItems(Customer customer, List<CartItem> items) {
        var cart = new Cart(customer);
        cart.setId(1L);
        cart.setItems(new ArrayList<>(items));
        return cart;
    }

    private CartItem testCartItem(Long bookId) {
        var item = new CartItem();
        item.setId(1L);
        item.setBookId(bookId);
        return item;
    }

    private void stubCustomerAndCart(Customer customer, Cart cart) {
        when(customerService.getOrCreateCustomer("kc-id-1", "Ivan", "ivan@example.com")).thenReturn(customer);
        when(cartRepository.insertIfAbsent(1L)).thenReturn(0);
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(cart));
    }

    @Test
    void getCart_returnsExistingCart() {
        var customer = testCustomer();
        var item = testCartItem(10L);
        var cart = testCartWithItems(customer, List.of(item));
        stubCustomerAndCart(customer, cart);
        when(bookCacheService.getBooks(List.of(10L)))
                .thenReturn(Map.of(10L, new BookDto(10L, "Book", "Author", BigDecimal.valueOf(500))));

        CartResponse result = cartService.getCart(userInfo);

        assertThat(result.id()).isEqualTo(1L);
        assertThat(result.items()).hasSize(1);
        assertThat(result.items().getFirst().bookTitle()).isEqualTo("Book");
        assertThat(result.totalPrice()).isEqualByComparingTo(BigDecimal.valueOf(500));
    }

    @Test
    void getCart_createsNewCartWhenNoneExists() {
        var customer = testCustomer();
        var newCart = testCartWithItems(customer, List.of());
        when(customerService.getOrCreateCustomer("kc-id-1", "Ivan", "ivan@example.com")).thenReturn(customer);
        when(cartRepository.insertIfAbsent(1L)).thenReturn(1);
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(newCart));

        CartResponse result = cartService.getCart(userInfo);

        assertThat(result.items()).isEmpty();
        assertThat(result.totalPrice()).isEqualByComparingTo(BigDecimal.ZERO);
        verify(cartRepository).insertIfAbsent(1L);
    }

    @Test
    void addBookToCart_addsSuccessfully() {
        var customer = testCustomer();
        var emptyCart = testCartWithItems(customer, List.of());
        var item = testCartItem(10L);
        var filledCart = testCartWithItems(customer, List.of(item));
        var book = new BookDto(10L, "Book", "Author", BigDecimal.valueOf(500));

        when(bookCacheService.getBook(10L)).thenReturn(book);
        stubCustomerAndCart(customer, emptyCart);
        when(cartItemRepository.insertIfAbsent(1L, 10L)).thenReturn(1);
        when(cartRepository.findWithItemsById(1L)).thenReturn(Optional.of(filledCart));
        when(bookCacheService.getBooks(List.of(10L))).thenReturn(Map.of(10L, book));

        CartResponse result = cartService.addBookToCart(userInfo, 10L);

        assertThat(result.items()).hasSize(1);
        assertThat(result.totalPrice()).isEqualByComparingTo(BigDecimal.valueOf(500));
    }

    @Test
    void addBookToCart_throwsWhenBookNotFound() {
        when(bookCacheService.getBook(99L)).thenThrow(new BookNotFoundException(99L));

        assertThatThrownBy(() -> cartService.addBookToCart(userInfo, 99L))
                .isInstanceOf(BookNotFoundException.class);
    }

    @Test
    void addBookToCart_throwsWhenBookServiceUnavailable() {
        when(bookCacheService.getBook(10L)).thenThrow(new BookServiceUnavailableException());

        assertThatThrownBy(() -> cartService.addBookToCart(userInfo, 10L))
                .isInstanceOf(BookServiceUnavailableException.class);
    }

    @Test
    void addBookToCart_throwsWhenBookAlreadyInCart() {
        var customer = testCustomer();
        var cart = testCartWithItems(customer, List.of(testCartItem(10L)));
        when(bookCacheService.getBook(10L))
                .thenReturn(new BookDto(10L, "Book", "Author", BigDecimal.valueOf(500)));
        stubCustomerAndCart(customer, cart);
        when(cartItemRepository.insertIfAbsent(1L, 10L)).thenReturn(0);

        assertThatThrownBy(() -> cartService.addBookToCart(userInfo, 10L))
                .isInstanceOf(BookAlreadyInCartException.class);
    }

    @Test
    void removeBookFromCart_removesSuccessfully() {
        var customer = testCustomer();
        var cart = testCartWithItems(customer, List.of(testCartItem(10L)));
        when(customerService.getOrCreateCustomer("kc-id-1", "Ivan", "ivan@example.com")).thenReturn(customer);
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(cart));
        when(cartItemRepository.deleteByCartIdAndBookId(1L, 10L)).thenReturn(1);

        cartService.removeBookFromCart(userInfo, 10L);

        verify(cartItemRepository).deleteByCartIdAndBookId(1L, 10L);
    }

    @Test
    void removeBookFromCart_throwsWhenBookNotInCart() {
        var customer = testCustomer();
        var cart = testCartWithItems(customer, List.of());
        when(customerService.getOrCreateCustomer("kc-id-1", "Ivan", "ivan@example.com")).thenReturn(customer);
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(cart));
        when(cartItemRepository.deleteByCartIdAndBookId(1L, 99L)).thenReturn(0);

        assertThatThrownBy(() -> cartService.removeBookFromCart(userInfo, 99L))
                .isInstanceOf(BookNotInCartException.class);
    }

    @Test
    void removeBookFromCart_throwsWhenCartNotFound() {
        var customer = testCustomer();
        when(customerService.getOrCreateCustomer("kc-id-1", "Ivan", "ivan@example.com")).thenReturn(customer);
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cartService.removeBookFromCart(userInfo, 10L))
                .isInstanceOf(CartNotFoundException.class);
    }

    @Test
    void clearCart_clearsSuccessfully() {
        var customer = testCustomer();
        var cart = testCartWithItems(customer, List.of(testCartItem(10L)));
        when(customerService.getOrCreateCustomer("kc-id-1", "Ivan", "ivan@example.com")).thenReturn(customer);
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(cart));
        when(cartItemRepository.deleteAllByCartId(1L)).thenReturn(1);

        cartService.clearCart(userInfo);

        verify(cartItemRepository).deleteAllByCartId(1L);
    }

    @Test
    void clearCart_throwsWhenCartAlreadyEmpty() {
        var customer = testCustomer();
        var cart = testCartWithItems(customer, List.of());
        when(customerService.getOrCreateCustomer("kc-id-1", "Ivan", "ivan@example.com")).thenReturn(customer);
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(cart));
        when(cartItemRepository.deleteAllByCartId(1L)).thenReturn(0);

        assertThatThrownBy(() -> cartService.clearCart(userInfo))
                .isInstanceOf(CartEmptyException.class);
    }

    @Test
    void clearCart_throwsWhenCartNotFound() {
        var customer = testCustomer();
        when(customerService.getOrCreateCustomer("kc-id-1", "Ivan", "ivan@example.com")).thenReturn(customer);
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cartService.clearCart(userInfo))
                .isInstanceOf(CartNotFoundException.class);
    }

    @Test
    void removeBookFromAllCarts_deletesItemsByBookId() {
        cartService.removeBookFromAllCarts(10L);

        verify(cartItemRepository).deleteByBookId(10L);
    }
}
