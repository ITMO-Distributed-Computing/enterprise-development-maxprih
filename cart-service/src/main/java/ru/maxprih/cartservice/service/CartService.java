package ru.maxprih.cartservice.service;

import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.maxprih.cartservice.dto.BookDto;
import ru.maxprih.cartservice.dto.CartItemResponse;
import ru.maxprih.cartservice.dto.CartResponse;
import ru.maxprih.cartservice.dto.UserInfo;
import ru.maxprih.cartservice.exception.BookAlreadyInCartException;
import ru.maxprih.cartservice.exception.BookNotFoundException;
import ru.maxprih.cartservice.exception.BookNotInCartException;
import ru.maxprih.cartservice.exception.CartEmptyException;
import ru.maxprih.cartservice.exception.CartNotFoundException;
import ru.maxprih.cartservice.model.Cart;
import ru.maxprih.cartservice.model.CartItem;
import ru.maxprih.cartservice.model.Customer;
import ru.maxprih.cartservice.repository.CartItemRepository;
import ru.maxprih.cartservice.repository.CartRepository;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class CartService {

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final CustomerService customerService;
    private final BookCacheService bookCacheService;

    @Transactional
    public CartResponse getCart(UserInfo userInfo) {
        Customer customer = customerService.getOrCreateCustomer(
                userInfo.keycloakId(), userInfo.name(), userInfo.email());
        Cart cart = getOrCreateCart(customer);
        return buildCartResponse(cart);
    }

    @Transactional
    public CartResponse addBookToCart(UserInfo userInfo, Long bookId) {
        validateBookExists(bookId);
        Customer customer = customerService.getOrCreateCustomer(
                userInfo.keycloakId(), userInfo.name(), userInfo.email());
        Cart cart = getOrCreateCart(customer);

        boolean alreadyInCart = cart.getItems().stream()
                .anyMatch(item -> item.getBookId().equals(bookId));
        if (alreadyInCart) {
            throw new BookAlreadyInCartException(bookId);
        }

        cart.getItems().add(new CartItem(cart, bookId));
        cartRepository.save(cart);
        return buildCartResponse(cart);
    }

    @Transactional
    public void removeBookFromCart(UserInfo userInfo, Long bookId) {
        Customer customer = customerService.getOrCreateCustomer(
                userInfo.keycloakId(), userInfo.name(), userInfo.email());
        Cart cart = cartRepository.findByCustomerId(customer.getId())
                .orElseThrow(() -> new CartNotFoundException(customer.getId()));

        CartItem itemToRemove = cart.getItems().stream()
                .filter(item -> item.getBookId().equals(bookId))
                .findFirst()
                .orElseThrow(() -> new BookNotInCartException(bookId));

        cart.getItems().remove(itemToRemove);
        cartRepository.save(cart);
    }

    @Transactional
    public void clearCart(UserInfo userInfo) {
        Customer customer = customerService.getOrCreateCustomer(
                userInfo.keycloakId(), userInfo.name(), userInfo.email());
        Cart cart = cartRepository.findByCustomerId(customer.getId())
                .orElseThrow(() -> new CartNotFoundException(customer.getId()));

        if (cart.getItems().isEmpty()) {
            throw new CartEmptyException(customer.getId());
        }

        cart.getItems().clear();
        cartRepository.save(cart);
    }

    @Transactional
    public void removeBookFromAllCarts(Long bookId) {
        cartItemRepository.deleteByBookId(bookId);
    }

    private Cart getOrCreateCart(Customer customer) {
        return cartRepository.findByCustomerId(customer.getId())
                .orElseGet(() -> cartRepository.save(new Cart(customer)));
    }

    private void validateBookExists(Long bookId) {
        try {
            bookCacheService.getBook(bookId);
        } catch (FeignException.NotFound e) {
            throw new BookNotFoundException(bookId);
        }
    }

    private CartResponse buildCartResponse(Cart cart) {
        List<Long> bookIds = cart.getItems().stream()
                .map(CartItem::getBookId)
                .toList();

        Map<Long, BookDto> bookMap = fetchBookDetails(bookIds);

        List<CartItemResponse> items = cart.getItems().stream()
                .map(item -> toCartItemResponse(item, bookMap))
                .toList();

        BigDecimal total = items.stream()
                .map(CartItemResponse::bookPrice)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new CartResponse(cart.getId(), items, total);
    }

    private Map<Long, BookDto> fetchBookDetails(List<Long> bookIds) {
        if (bookIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, BookDto> result = new HashMap<>();
        for (Long bookId : bookIds) {
            try {
                BookDto book = bookCacheService.getBook(bookId);
                result.put(book.id(), book);
            } catch (FeignException e) {
                // skip unavailable books
            }
        }
        return result;
    }

    private CartItemResponse toCartItemResponse(CartItem item, Map<Long, BookDto> bookMap) {
        BookDto book = bookMap.get(item.getBookId());
        return new CartItemResponse(
                item.getBookId(),
                book != null ? book.title() : "Unknown",
                book != null ? book.author() : "Unknown",
                book != null ? book.price() : BigDecimal.ZERO
        );
    }
}
