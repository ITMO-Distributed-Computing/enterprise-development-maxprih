--liquibase formatted sql

--changeset maxprih:005-insert-sample-data
INSERT INTO books (title, author, price) VALUES
    ('Война и мир', 'Лев Толстой', 890.00),
    ('Преступление и наказание', 'Фёдор Достоевский', 650.00),
    ('Мастер и Маргарита', 'Михаил Булгаков', 750.00),
    ('Евгений Онегин', 'Александр Пушкин', 450.00),
    ('Мёртвые души', 'Николай Гоголь', 520.00),
    ('Анна Каренина', 'Лев Толстой', 830.00);

INSERT INTO customers (keycloak_id, name, email) VALUES
    ('00000000-0000-0000-0000-000000000001', 'Иван Иванов', 'ivan@example.com');
