package ru.maxprih.bookstore.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record BookRequest(
        @NotBlank String title,
        @NotBlank String author,
        @NotNull @Positive BigDecimal price
) {}
