package ru.maxprih.cartservice.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.hateoas.EntityModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.maxprih.cartservice.assembler.CartModelAssembler;
import ru.maxprih.cartservice.dto.AddToCartRequest;
import ru.maxprih.cartservice.dto.CartResponse;
import ru.maxprih.cartservice.dto.UserInfo;
import ru.maxprih.cartservice.service.CartService;

@RestController
@RequestMapping("/api/cart")
@RequiredArgsConstructor
public class CartController {

    private final CartService cartService;
    private final CartModelAssembler cartAssembler;

    @GetMapping
    public EntityModel<CartResponse> getCart(JwtAuthenticationToken auth) {
        return cartAssembler.toModel(cartService.getCart(extractUserInfo(auth)));
    }

    @PostMapping("/items")
    public ResponseEntity<EntityModel<CartResponse>> addToCart(
            JwtAuthenticationToken auth,
            @Valid @RequestBody AddToCartRequest request) {
        CartResponse response = cartService.addBookToCart(extractUserInfo(auth), request.bookId());
        return ResponseEntity.status(HttpStatus.CREATED).body(cartAssembler.toModel(response));
    }

    @DeleteMapping("/items/{bookId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeFromCart(JwtAuthenticationToken auth, @PathVariable Long bookId) {
        cartService.removeBookFromCart(extractUserInfo(auth), bookId);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clearCart(JwtAuthenticationToken auth) {
        cartService.clearCart(extractUserInfo(auth));
    }

    private UserInfo extractUserInfo(JwtAuthenticationToken auth) {
        return new UserInfo(
                auth.getToken().getSubject(),
                auth.getToken().getClaimAsString("preferred_username"),
                auth.getToken().getClaimAsString("email")
        );
    }
}
