--liquibase formatted sql

--changeset maxprih:001-create-customers
CREATE TABLE customers (
    id BIGSERIAL PRIMARY KEY,
    keycloak_id VARCHAR(255) NOT NULL UNIQUE,
    name VARCHAR(255) NOT NULL,
    email VARCHAR(255) NOT NULL
);
