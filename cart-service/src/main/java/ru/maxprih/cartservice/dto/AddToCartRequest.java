package ru.maxprih.cartservice.dto;

import jakarta.validation.constraints.NotNull;

public record AddToCartRequest(
        @NotNull Long bookId
) {}
