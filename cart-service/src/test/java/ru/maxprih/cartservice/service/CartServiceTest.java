package ru.maxprih.cartservice.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.maxprih.cartservice.client.BookServiceClient;
import ru.maxprih.cartservice.dto.BookDto;
import ru.maxprih.cartservice.dto.CartResponse;
import ru.maxprih.cartservice.dto.UserInfo;
import ru.maxprih.cartservice.exception.BookAlreadyInCartException;
import ru.maxprih.cartservice.exception.BookNotInCartException;
import ru.maxprih.cartservice.exception.CartEmptyException;
import ru.maxprih.cartservice.exception.CartNotFoundException;
import ru.maxprih.cartservice.model.Cart;
import ru.maxprih.cartservice.model.CartItem;
import ru.maxprih.cartservice.model.Customer;
import ru.maxprih.cartservice.repository.CartRepository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    @Mock
    private CartRepository cartRepository;

    @Mock
    private CustomerService customerService;

    @Mock
    private BookServiceClient bookServiceClient;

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

    @Test
    void getCart_returnsExistingCart() {
        var customer = testCustomer();
        var item = new CartItem();
        item.setId(1L);
        item.setBookId(10L);
        var cart = testCartWithItems(customer, List.of(item));

        when(customerService.getOrCreateCustomer("kc-id-1", "Ivan", "ivan@example.com")).thenReturn(customer);
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(cart));
        when(bookServiceClient.getBooksByIds(List.of(10L)))
                .thenReturn(List.of(new BookDto(10L, "Book", "Author", BigDecimal.valueOf(500))));

        CartResponse result = cartService.getCart(userInfo);

        assertThat(result.id()).isEqualTo(1L);
        assertThat(result.items()).hasSize(1);
        assertThat(result.items().getFirst().bookTitle()).isEqualTo("Book");
        assertThat(result.totalPrice()).isEqualByComparingTo(BigDecimal.valueOf(500));
    }

    @Test
    void getCart_createsNewCartWhenNoneExists() {
        var customer = testCustomer();
        var newCart = new Cart(customer);
        newCart.setId(1L);
        newCart.setItems(new ArrayList<>());

        when(customerService.getOrCreateCustomer("kc-id-1", "Ivan", "ivan@example.com")).thenReturn(customer);
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.empty());
        when(cartRepository.save(any(Cart.class))).thenReturn(newCart);

        CartResponse result = cartService.getCart(userInfo);

        assertThat(result.items()).isEmpty();
        assertThat(result.totalPrice()).isEqualByComparingTo(BigDecimal.ZERO);
        verify(cartRepository).save(any(Cart.class));
    }

    @Test
    void addBookToCart_addsSuccessfully() {
        var customer = testCustomer();
        var cart = testCartWithItems(customer, List.of());

        when(bookServiceClient.getBook(10L))
                .thenReturn(new BookDto(10L, "Book", "Author", BigDecimal.valueOf(500)));
        when(customerService.getOrCreateCustomer("kc-id-1", "Ivan", "ivan@example.com")).thenReturn(customer);
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(cart));
        when(cartRepository.save(any(Cart.class))).thenReturn(cart);
        when(bookServiceClient.getBooksByIds(List.of(10L)))
                .thenReturn(List.of(new BookDto(10L, "Book", "Author", BigDecimal.valueOf(500))));

        CartResponse result = cartService.addBookToCart(userInfo, 10L);

        assertThat(result.items()).hasSize(1);
        verify(cartRepository).save(cart);
    }

    @Test
    void addBookToCart_throwsWhenBookAlreadyInCart() {
        var customer = testCustomer();
        var existingItem = new CartItem();
        existingItem.setId(1L);
        existingItem.setBookId(10L);
        var cart = testCartWithItems(customer, List.of(existingItem));

        when(bookServiceClient.getBook(10L))
                .thenReturn(new BookDto(10L, "Book", "Author", BigDecimal.valueOf(500)));
        when(customerService.getOrCreateCustomer("kc-id-1", "Ivan", "ivan@example.com")).thenReturn(customer);
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(cart));

        assertThatThrownBy(() -> cartService.addBookToCart(userInfo, 10L))
                .isInstanceOf(BookAlreadyInCartException.class);
    }

    @Test
    void removeBookFromCart_removesSuccessfully() {
        var customer = testCustomer();
        var item = new CartItem();
        item.setId(1L);
        item.setBookId(10L);
        var cart = testCartWithItems(customer, List.of(item));

        when(customerService.getOrCreateCustomer("kc-id-1", "Ivan", "ivan@example.com")).thenReturn(customer);
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(cart));

        cartService.removeBookFromCart(userInfo, 10L);

        assertThat(cart.getItems()).isEmpty();
        verify(cartRepository).save(cart);
    }

    @Test
    void removeBookFromCart_throwsWhenBookNotInCart() {
        var customer = testCustomer();
        var cart = testCartWithItems(customer, List.of());

        when(customerService.getOrCreateCustomer("kc-id-1", "Ivan", "ivan@example.com")).thenReturn(customer);
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(cart));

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
        var item = new CartItem();
        item.setId(1L);
        item.setBookId(10L);
        var cart = testCartWithItems(customer, List.of(item));

        when(customerService.getOrCreateCustomer("kc-id-1", "Ivan", "ivan@example.com")).thenReturn(customer);
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(cart));

        cartService.clearCart(userInfo);

        assertThat(cart.getItems()).isEmpty();
        verify(cartRepository).save(cart);
    }

    @Test
    void clearCart_throwsWhenCartAlreadyEmpty() {
        var customer = testCustomer();
        var cart = testCartWithItems(customer, List.of());

        when(customerService.getOrCreateCustomer("kc-id-1", "Ivan", "ivan@example.com")).thenReturn(customer);
        when(cartRepository.findByCustomerId(1L)).thenReturn(Optional.of(cart));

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
}
