CREATE USER bookstore WITH PASSWORD 'bookstore' LOGIN;
CREATE DATABASE bookstore_books OWNER bookstore;
CREATE DATABASE bookstore_carts OWNER bookstore;
CREATE DATABASE keycloak OWNER bookstore;
