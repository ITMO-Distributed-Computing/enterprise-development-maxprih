package ru.maxprih.cartservice.service;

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
import ru.maxprih.cartservice.exception.BookServiceUnavailableException;
import ru.maxprih.cartservice.exception.CartEmptyException;
import ru.maxprih.cartservice.exception.CartNotFoundException;
import ru.maxprih.cartservice.model.Cart;
import ru.maxprih.cartservice.model.CartItem;
import ru.maxprih.cartservice.model.Customer;
import ru.maxprih.cartservice.repository.CartItemRepository;
import ru.maxprih.cartservice.repository.CartRepository;

import java.math.BigDecimal;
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
        Customer customer = customer(userInfo);
        return buildCartResponse(getOrCreateCart(customer));
    }

    @Transactional
    public CartResponse addBookToCart(UserInfo userInfo, Long bookId) {
        validateBookExists(bookId);
        Customer customer = customer(userInfo);
        Cart cart = getOrCreateCart(customer);
        int inserted = cartItemRepository.insertIfAbsent(cart.getId(), bookId);
        if (inserted == 0) {
            throw new BookAlreadyInCartException(bookId);
        }
        return buildCartResponse(reload(cart.getId()));
    }

    @Transactional
    public void removeBookFromCart(UserInfo userInfo, Long bookId) {
        Customer customer = customer(userInfo);
        Cart cart = cartRepository.findByCustomerId(customer.getId())
                .orElseThrow(() -> new CartNotFoundException(customer.getId()));
        int deleted = cartItemRepository.deleteByCartIdAndBookId(cart.getId(), bookId);
        if (deleted == 0) {
            throw new BookNotInCartException(bookId);
        }
    }

    @Transactional
    public void clearCart(UserInfo userInfo) {
        Customer customer = customer(userInfo);
        Cart cart = cartRepository.findByCustomerId(customer.getId())
                .orElseThrow(() -> new CartNotFoundException(customer.getId()));
        int deleted = cartItemRepository.deleteAllByCartId(cart.getId());
        if (deleted == 0) {
            throw new CartEmptyException(customer.getId());
        }
    }

    @Transactional
    public void removeBookFromAllCarts(Long bookId) {
        cartItemRepository.deleteByBookId(bookId);
    }

    private Customer customer(UserInfo userInfo) {
        return customerService.getOrCreateCustomer(
                userInfo.keycloakId(), userInfo.name(), userInfo.email());
    }

    private Cart getOrCreateCart(Customer customer) {
        cartRepository.insertIfAbsent(customer.getId());
        return cartRepository.findByCustomerId(customer.getId())
                .orElseThrow(() -> new CartNotFoundException(customer.getId()));
    }

    private Cart reload(Long cartId) {
        return cartRepository.findWithItemsById(cartId)
                .orElseThrow(() -> new CartNotFoundException(cartId));
    }

    private void validateBookExists(Long bookId) {
        try {
            bookCacheService.getBook(bookId);
        } catch (BookNotFoundException | BookServiceUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new BookServiceUnavailableException(e);
        }
    }

    private CartResponse buildCartResponse(Cart cart) {
        List<Long> bookIds = cart.getItems().stream()
                .map(CartItem::getBookId)
                .toList();
        Map<Long, BookDto> bookMap = bookIds.isEmpty() ? Map.of() : bookCacheService.getBooks(bookIds);

        List<CartItemResponse> items = cart.getItems().stream()
                .map(item -> toCartItemResponse(item, bookMap))
                .toList();

        BigDecimal total = items.stream()
                .map(CartItemResponse::bookPrice)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new CartResponse(cart.getId(), items, total);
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
