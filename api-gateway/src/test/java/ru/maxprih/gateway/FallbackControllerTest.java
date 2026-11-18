package ru.maxprih.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@TestPropertySource(properties = {
        "BOOK_SERVICE_URL=http://127.0.0.1:1",
        "CART_SERVICE_URL=http://127.0.0.1:1"
})
class FallbackControllerTest {

    @Autowired
    private WebTestClient webTestClient;

    @Test
    void bookRouteReturns503WhenDownstreamIsDown() {
        webTestClient.get().uri("/api/books")
                .exchange()
                .expectStatus().isEqualTo(HttpStatus.SERVICE_UNAVAILABLE)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Service Unavailable");
    }

    @Test
    void cartRouteReturns503WhenDownstreamIsDown() {
        webTestClient.get().uri("/api/cart")
                .exchange()
                .expectStatus().isEqualTo(HttpStatus.SERVICE_UNAVAILABLE)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Service Unavailable");
    }
}
