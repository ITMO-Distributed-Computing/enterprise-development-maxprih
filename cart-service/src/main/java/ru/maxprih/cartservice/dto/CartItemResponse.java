package ru.maxprih.cartservice.dto;

import java.math.BigDecimal;

public record CartItemResponse(
        Long bookId,
        String bookTitle,
        String bookAuthor,
        BigDecimal bookPrice
) {}
