package ru.maxprih.cartservice.dto;

import java.math.BigDecimal;

public record BookEvent(
        Long id,
        String title,
        String author,
        BigDecimal price,
        EventType eventType
) {
    public enum EventType {
        CREATED, UPDATED, DELETED
    }
}
