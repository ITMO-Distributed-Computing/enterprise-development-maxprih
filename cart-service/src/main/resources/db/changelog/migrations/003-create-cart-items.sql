--liquibase formatted sql

--changeset maxprih:003-create-cart-items
CREATE TABLE cart_items (
    id BIGSERIAL PRIMARY KEY,
    cart_id BIGINT NOT NULL,
    book_id BIGINT NOT NULL,
    CONSTRAINT fk_cart_items_cart FOREIGN KEY (cart_id) REFERENCES carts (id),
    CONSTRAINT uk_cart_items_cart_book UNIQUE (cart_id, book_id)
);
