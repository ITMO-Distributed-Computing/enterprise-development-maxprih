--liquibase formatted sql

--changeset maxprih:004-insert-sample-data
INSERT INTO customers (keycloak_id, name, email) VALUES
    ('00000000-0000-0000-0000-000000000001', 'Иван Иванов', 'ivan@example.com');
