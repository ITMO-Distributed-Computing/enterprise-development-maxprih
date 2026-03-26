package ru.maxprih.cartservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import ru.maxprih.cartservice.assembler.CartModelAssembler;
import ru.maxprih.cartservice.config.SecurityConfig;
import ru.maxprih.cartservice.dto.AddToCartRequest;
import ru.maxprih.cartservice.dto.CartItemResponse;
import ru.maxprih.cartservice.dto.CartResponse;
import ru.maxprih.cartservice.dto.UserInfo;
import ru.maxprih.cartservice.exception.BookAlreadyInCartException;
import ru.maxprih.cartservice.exception.CartEmptyException;
import ru.maxprih.cartservice.exception.CartNotFoundException;
import ru.maxprih.cartservice.service.CartService;

import java.math.BigDecimal;
import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CartController.class)
@Import({CartModelAssembler.class, SecurityConfig.class})
class CartControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private CartService cartService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private CartResponse cartWithOneItem() {
        return new CartResponse(1L,
                List.of(new CartItemResponse(10L, "Test Book", "Author", BigDecimal.valueOf(500))),
                BigDecimal.valueOf(500));
    }

    private CartResponse emptyCart() {
        return new CartResponse(1L, List.of(), BigDecimal.ZERO);
    }

    @Test
    void getCart_returnsCartWithItems() throws Exception {
        when(cartService.getCart(any(UserInfo.class))).thenReturn(cartWithOneItem());

        mockMvc.perform(get("/api/cart")
                        .with(jwt().jwt(j -> j
                                .subject("test-kc-id")
                                .claim("preferred_username", "testuser")
                                .claim("email", "test@example.com"))
                                .authorities(new SimpleGrantedAuthority("ROLE_user"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].bookId").value(10))
                .andExpect(jsonPath("$.items[0].bookTitle").value("Test Book"))
                .andExpect(jsonPath("$.totalPrice").value(500))
                .andExpect(jsonPath("$._links.self.href").exists())
                .andExpect(jsonPath("$._links.addItem.href").exists());
    }

    @Test
    void getCart_returnsEmptyCart() throws Exception {
        when(cartService.getCart(any(UserInfo.class))).thenReturn(emptyCart());

        mockMvc.perform(get("/api/cart")
                        .with(jwt().jwt(j -> j
                                .subject("test-kc-id")
                                .claim("preferred_username", "testuser")
                                .claim("email", "test@example.com"))
                                .authorities(new SimpleGrantedAuthority("ROLE_user"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.totalPrice").value(0));
    }

    @Test
    void getCart_withoutAuth_returns401() throws Exception {
        mockMvc.perform(get("/api/cart"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void addToCart_returns201() throws Exception {
        var request = new AddToCartRequest(10L);
        when(cartService.addBookToCart(any(UserInfo.class), eq(10L))).thenReturn(cartWithOneItem());

        mockMvc.perform(post("/api/cart/items")
                        .with(jwt().jwt(j -> j
                                .subject("test-kc-id")
                                .claim("preferred_username", "testuser")
                                .claim("email", "test@example.com"))
                                .authorities(new SimpleGrantedAuthority("ROLE_user")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].bookId").value(10));
    }

    @Test
    void addToCart_duplicateBook_returns409() throws Exception {
        var request = new AddToCartRequest(10L);
        when(cartService.addBookToCart(any(UserInfo.class), eq(10L)))
                .thenThrow(new BookAlreadyInCartException(10L));

        mockMvc.perform(post("/api/cart/items")
                        .with(jwt().jwt(j -> j
                                .subject("test-kc-id")
                                .claim("preferred_username", "testuser")
                                .claim("email", "test@example.com"))
                                .authorities(new SimpleGrantedAuthority("ROLE_user")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict());
    }

    @Test
    void removeFromCart_returns204() throws Exception {
        doNothing().when(cartService).removeBookFromCart(any(UserInfo.class), eq(10L));

        mockMvc.perform(delete("/api/cart/items/10")
                        .with(jwt().jwt(j -> j
                                .subject("test-kc-id")
                                .claim("preferred_username", "testuser")
                                .claim("email", "test@example.com"))
                                .authorities(new SimpleGrantedAuthority("ROLE_user"))))
                .andExpect(status().isNoContent());
    }

    @Test
    void removeFromCart_cartNotFound_returns404() throws Exception {
        doThrow(new CartNotFoundException(1L)).when(cartService)
                .removeBookFromCart(any(UserInfo.class), eq(10L));

        mockMvc.perform(delete("/api/cart/items/10")
                        .with(jwt().jwt(j -> j
                                .subject("test-kc-id")
                                .claim("preferred_username", "testuser")
                                .claim("email", "test@example.com"))
                                .authorities(new SimpleGrantedAuthority("ROLE_user"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void clearCart_returns204() throws Exception {
        doNothing().when(cartService).clearCart(any(UserInfo.class));

        mockMvc.perform(delete("/api/cart")
                        .with(jwt().jwt(j -> j
                                .subject("test-kc-id")
                                .claim("preferred_username", "testuser")
                                .claim("email", "test@example.com"))
                                .authorities(new SimpleGrantedAuthority("ROLE_user"))))
                .andExpect(status().isNoContent());
    }

    @Test
    void clearCart_emptyCart_returns400() throws Exception {
        doThrow(new CartEmptyException(1L)).when(cartService).clearCart(any(UserInfo.class));

        mockMvc.perform(delete("/api/cart")
                        .with(jwt().jwt(j -> j
                                .subject("test-kc-id")
                                .claim("preferred_username", "testuser")
                                .claim("email", "test@example.com"))
                                .authorities(new SimpleGrantedAuthority("ROLE_user"))))
                .andExpect(status().isBadRequest());
    }
}
