package ru.maxprih.cartservice.dto;

public record UserInfo(
        String keycloakId,
        String name,
        String email
) {}
