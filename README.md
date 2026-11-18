[![Review Assignment Due Date](https://classroom.github.com/assets/deadline-readme-button-22041afd0340ce965d47ae6ef1cefeee28c7c493a6346c4f15d667ab976d596c.svg)](https://classroom.github.com/a/v9cQFoXZ)

# Электронный книжный магазин

Микросервисное веб-приложение книжного магазина: просмотр каталога книг с ценами, добавление книги в корзину, просмотр корзины, удаление книги из корзины. Стек: Java 21, Spring Boot 3.4, Spring Cloud Gateway, PostgreSQL, RabbitMQ, Redis, Keycloak.

## Документация

- [Курс «Enterprise-разработка»](docs/report.md): модель предметной области, варианты использования, диаграммы классов и последовательности.
- [Распределённые веб-сервисы, этап 1 - распределённая архитектура](docs/rvs/lab1-report.md): выбор СУБД, брокера сообщений, платформы развёртывания и балансировщика нагрузки; целевая архитектура в диаграммах UML.
- [Распределённые веб-сервисы, этап 2](docs/rvs/lab2-report.md): реализация, модель [нагрузки](docs/rvs/load-model.md) и модель [отказов](docs/rvs/failure-model.md). Кластер поднимается командой `k8s/deploy.sh up`.
