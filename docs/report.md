## Электронный книжный магазин

**Тема:** Электронный книжный магазин. Реализовать операции: показать список книг с ценами, добавить книгу в корзину, показать корзину, удалить книгу из корзины.

---

## 1. Модель предметной области

### 1.1 Выделение понятий

| Понятие | Обоснование |
|---------|-------------|
| **Книга (Book)** | Основная сущность — товар магазина, имеет название, автора и цену |
| **Покупатель (Customer)** | Пользователь системы, аутентифицированный через внешний провайдер (Keycloak); просматривает книги и формирует корзину |
| **Корзина (Cart)** | Набор книг, отобранных покупателем для покупки |
| **Элемент корзины (CartItem)** | Связующее понятие между корзиной и конкретной книгой |

### 1.2 Диаграмма классов этапа анализа

Файл: [`domain-model.puml`](domain-model.puml)

**Отношения:**
- **Покупатель — Корзина:** композиция (1 к 1). У каждого покупателя есть ровно одна корзина.
- **Корзина — Элемент корзины:** композиция (1 ко многим). Корзина состоит из элементов; при очистке корзины элементы удаляются.
- **Элемент корзины — Книга:** ассоциация (многие к 1). Каждый элемент корзины ссылается на конкретную книгу.

---

## 2. Варианты использования

### 2.1 Диаграмма вариантов использования

Файл: [`use-case-diagram.puml`](use-case-diagram.puml)

Действующее лицо (актор): **Покупатель**

Варианты использования:
- UC1: Просмотр списка книг с ценами
- UC2: Добавление книги в корзину (включает UC1)
- UC3: Просмотр корзины
- UC4: Удаление книги из корзины (включает UC3)
- UC5: Поиск книги по названию
- UC6: Очистка корзины (включает UC3)

### 2.2 Текстовое описание вариантов использования

---

#### UC1: Просмотр списка книг с ценами

**Актор:** Покупатель

**Цель:** Ознакомиться с ассортиментом книг и их ценами

**Предусловие:** Покупатель открыл приложение книжного магазина

**Постусловие (успех):** Покупателю отображён полный список доступных книг с названиями, авторами и ценами

**Постусловие (отказ):** Покупатель уведомлён, что каталог пуст

**Основной сценарий:**
1. Покупатель запрашивает каталог книг
2. Система загружает список всех доступных книг из хранилища
3. Система обнаруживает, что список не пуст
4. Система отображает список книг с указанием названия, автора и цены

**Альтернатива 3а.** Каталог пуст → система выдаёт сообщение «Каталог книг пуст»

---

#### UC2: Добавление книги в корзину

**Актор:** Покупатель

**Цель:** Добавить выбранную книгу в корзину для дальнейшей покупки

**Предусловие:** Покупатель просматривает каталог книг (UC1); каталог содержит хотя бы одну книгу

**Постусловие (успех):** Книга добавлена в корзину покупателя; покупатель уведомлён об успешном добавлении

**Постусловие (отказ):** Корзина не изменена; покупатель уведомлён о причине

**Основной сценарий:**
1. Покупатель нажимает «В корзину» рядом с выбранной книгой
2. Система получает данные о выбранной книге
3. Система загружает текущую корзину покупателя
4. Система проверяет, что выбранная книга отсутствует в корзине
5. Система создаёт новый элемент корзины и добавляет его
6. Система сохраняет обновлённую корзину
7. Система выдаёт сообщение «Книга добавлена в корзину»

**Альтернатива 4а.** Книга уже в корзине → система выдаёт «Книга уже находится в корзине», корзина не изменяется

---

#### UC3: Просмотр корзины

**Актор:** Покупатель

**Цель:** Просмотреть содержимое корзины и итоговую стоимость

**Предусловие:** Покупатель авторизован в системе

**Постусловие (успех):** Покупателю отображено содержимое корзины с итоговой стоимостью

**Постусловие (отказ):** Покупатель уведомлён, что корзина пуста

**Основной сценарий:**
1. Покупатель запрашивает просмотр корзины
2. Система загружает корзину покупателя
3. Система получает список элементов корзины
4. Система обнаруживает, что корзина не пуста
5. Система вычисляет итоговую стоимость
6. Система отображает список книг в корзине (название, автор, цена) и итоговую стоимость

**Альтернатива 4а.** Корзина пуста → система выдаёт сообщение «Корзина пуста»

---

#### UC4: Удаление книги из корзины

**Актор:** Покупатель

**Цель:** Убрать ненужную книгу из корзины

**Предусловие:** Покупатель просматривает корзину (UC3); корзина содержит хотя бы одну книгу

**Постусловие (успех):** Выбранный элемент удалён из корзины; обновлённая корзина отображена

**Постусловие (отказ):** Корзина не изменена; покупатель уведомлён

**Основной сценарий:**
1. Покупатель нажимает «Удалить» рядом с выбранной книгой
2. Система загружает корзину покупателя
3. Система находит элемент корзины с указанной книгой
4. Система удаляет найденный элемент из корзины
5. Система сохраняет обновлённую корзину
6. Система отображает обновлённую корзину

**Альтернатива 3а.** Книга не найдена в корзине → система выдаёт «Книга отсутствует в корзине», корзина не изменяется

---

#### UC5: Поиск книги по названию

**Актор:** Покупатель

**Цель:** Найти нужную книгу по ключевому слову в названии

**Предусловие:** Покупатель находится на странице каталога

**Постусловие (успех):** Покупателю отображён список найденных книг

**Постусловие (отказ):** Покупатель уведомлён, что книги не найдены

**Основной сценарий:**
1. Покупатель вводит ключевое слово в поле поиска и нажимает «Найти»
2. Система выполняет поиск книг, названия которых содержат введённое ключевое слово
3. Система обнаруживает совпадения
4. Система отображает список найденных книг с названием, автором и ценой

**Альтернатива 3а.** Совпадения не найдены → система выдаёт «По вашему запросу ничего не найдено»

---

#### UC6: Очистка корзины

**Актор:** Покупатель

**Цель:** Удалить все книги из корзины

**Предусловие:** Покупатель просматривает корзину (UC3); корзина содержит хотя бы одну книгу

**Постусловие (успех):** Корзина пуста; покупатель уведомлён

**Постусловие (отказ):** Корзина не изменена; покупатель уведомлён

**Основной сценарий:**
1. Покупатель нажимает «Очистить корзину»
2. Система загружает корзину покупателя
3. Система обнаруживает, что корзина не пуста
4. Система удаляет все элементы из корзины
5. Система сохраняет обновлённую (пустую) корзину
6. Система отображает сообщение «Корзина очищена»

**Альтернатива 3а.** Корзина уже пуста → система выдаёт «Корзина уже пуста»

---

## 3. Спецификация структуры системы

### 3.1 Диаграмма классов этапа проектирования

Файл: [`design-class-diagram.puml`](design-class-diagram.puml)

#### Слой сущностей (Entities)

| Класс | Атрибуты |
|-------|----------|
| **Book** | id : Long, title : String, author : String, price : BigDecimal |
| **Customer** | id : Long, keycloakId : String, name : String, email : String |
| **Cart** | id : Long, customer : Customer, items : List\<CartItem\> |
| **CartItem** | id : Long, cart : Cart, book : Book |

#### Слой репозиториев (Repositories)

| Интерфейс | Операции |
|-----------|----------|
| **BookRepository** | findAll() : List\<Book\>, findById(id) : Optional\<Book\>, findByTitleContainingIgnoreCase(keyword) : List\<Book\> |
| **CustomerRepository** | findById(id) : Optional\<Customer\>, findByKeycloakId(keycloakId) : Optional\<Customer\>, save(customer) : Customer |
| **CartRepository** | findByCustomerId(customerId) : Optional\<Cart\>, save(cart) : Cart |
| **CartItemRepository** | (наследует JpaRepository) |

#### Слой сервисов (Services)

| Класс | Зависимости | Операции |
|-------|-------------|----------|
| **BookService** | bookRepository : BookRepository | findAll() : List\<Book\>, findById(id) : Book, searchByTitle(keyword) : List\<Book\> |
| **CustomerService** | customerRepository : CustomerRepository | findById(id) : Customer, findByKeycloakId(keycloakId) : Customer, createCustomer(keycloakId, name, email) : Customer |
| **CartService** | cartRepository : CartRepository, bookRepository : BookRepository, customerRepository : CustomerRepository | getCart(customerId) : Cart, addBookToCart(customerId, bookId) : Cart, removeBookFromCart(customerId, bookId) : void, clearCart(customerId) : void, getTotalPrice(customerId) : BigDecimal |

#### Слой контроллеров (Controllers)

| Класс | Зависимости | Операции |
|-------|-------------|----------|
| **BookController** | bookService : BookService | getBooks() : List\<Book\>, searchBooks(keyword) : List\<Book\> |
| **CartController** | cartService : CartService | getCart() : Cart, addToCart(bookId) : Cart, removeFromCart(bookId) : void, clearCart() : void |

#### Слой представления (UI)

| Класс | Зависимости |
|-------|-------------|
| **UI** | bookController : BookController, cartController : CartController |

### 3.2 Отношения между классами

- **Customer ◆— Cart:** композиция (1 к 0..1). Покупатель владеет своей корзиной; корзина создаётся при первом обращении.
- **Cart ◆— CartItem:** композиция (1 ко многим). Корзина владеет элементами (cascade ALL, orphanRemoval).
- **CartItem → Book:** ассоциация (многие к 1). Элемент корзины ссылается на книгу.
- **BookService ⟶ BookRepository:** зависимость.
- **CustomerService ⟶ CustomerRepository:** зависимость.
- **CartService ⟶ CartRepository, BookRepository, CustomerRepository:** зависимость.
- **BookController ⟶ BookService:** зависимость (контроллер делегирует бизнес-логику сервису).
- **CartController ⟶ CartService:** зависимость (контроллер делегирует бизнес-логику сервису).
- **UI ⟶ BookController, CartController:** зависимость (UI вызывает методы контроллеров).

## 4. Спецификации поведения системы

### 4.1 Диаграммы последовательности

Для каждого сценария каждого варианта использования построена **отдельная** диаграмма последовательности.

На диаграммах используются стереотипы участников:
- **actor** — действующее лицо (Покупатель)
- **boundary** — граничный объект (UI)
- **control** — контроллер / сервис (BookController, CartController, BookService, CartService)
- **entity** — репозиторий (BookRepository, CartRepository, CustomerRepository)

---

#### 4.1.1 UC1: Просмотр списка книг — основной сценарий

Файл: [`seq-uc1-view-books.puml`](seq-uc1-view-books.puml)

| Шаг | Источник | Получатель | Сообщение |
|-----|----------|------------|-----------|
| 1 | Покупатель | UI | запросить каталог книг |
| 2 | UI | BookController | `getBooks()` |
| 3 | BookController | BookService | `findAll()` |
| 4 | BookService | BookRepository | `findAll()` |
| 5 | BookRepository | BookService | `books : List<Book>` (не пуст) |
| 6 | BookService | BookController | `books : List<Book>` |
| 7 | BookController | UI | `books : List<Book>` |
| 8 | UI | Покупатель | отобразить список книг |

#### 4.1.2 UC1: Просмотр списка книг — альтернатива 3а (каталог пуст)

Файл: [`seq-uc1-view-books-empty.puml`](seq-uc1-view-books-empty.puml)

| Шаг | Источник | Получатель | Сообщение |
|-----|----------|------------|-----------|
| 1 | Покупатель | UI | запросить каталог книг |
| 2 | UI | BookController | `getBooks()` |
| 3 | BookController | BookService | `findAll()` |
| 4 | BookService | BookRepository | `findAll()` |
| 5 | BookRepository | BookService | `books : List<Book>` (пуст) |
| 6 | BookService | BookController | пустой список |
| 7 | BookController | UI | пустой список |
| 8 | UI | Покупатель | «Каталог книг пуст» |

---

#### 4.1.3 UC2: Добавление книги в корзину — основной сценарий

Файл: [`seq-uc2-add-to-cart-success.puml`](seq-uc2-add-to-cart-success.puml)

| Шаг | Источник | Получатель | Сообщение |
|-----|----------|------------|-----------|
| 1 | Покупатель | UI | нажать «В корзину» (bookId) |
| 2 | UI | CartController | `addToCart(bookId)` |
| 3 | CartController | CartService | `addBookToCart(customerId, bookId)` |
| 4 | CartService | CustomerRepository | `findById(customerId)` |
| 5 | CustomerRepository | CartService | `customer : Customer` |
| 6 | CartService | BookRepository | `findById(bookId)` |
| 7 | BookRepository | CartService | `book : Book` |
| 8 | CartService | CartRepository | `findByCustomerId(customerId)` |
| 9 | CartRepository | CartService | `cart : Cart` |
| 10 | CartService | — | книга отсутствует в корзине; создаёт CartItem и добавляет |
| 11 | CartService | CartRepository | `save(cart)` |
| 12 | CartService | CartController | `cart : Cart` |
| 13 | CartController | UI | успех |
| 14 | UI | Покупатель | «Книга добавлена в корзину» |

#### 4.1.4 UC2: Добавление книги в корзину — альтернатива 4а (книга уже в корзине)

Файл: [`seq-uc2-add-to-cart-duplicate.puml`](seq-uc2-add-to-cart-duplicate.puml)

| Шаг | Источник | Получатель | Сообщение |
|-----|----------|------------|-----------|
| 1 | Покупатель | UI | нажать «В корзину» (bookId) |
| 2 | UI | CartController | `addToCart(bookId)` |
| 3 | CartController | CartService | `addBookToCart(customerId, bookId)` |
| 4 | CartService | CustomerRepository | `findById(customerId)` |
| 5 | CustomerRepository | CartService | `customer : Customer` |
| 6 | CartService | BookRepository | `findById(bookId)` |
| 7 | BookRepository | CartService | `book : Book` |
| 8 | CartService | CartRepository | `findByCustomerId(customerId)` |
| 9 | CartRepository | CartService | `cart : Cart` |
| 10 | CartService | — | книга уже в корзине → `BookAlreadyInCartException` |
| 11 | CartController | UI | ошибка |
| 12 | UI | Покупатель | «Книга уже находится в корзине» |

---

#### 4.1.5 UC3: Просмотр корзины — основной сценарий (корзина не пуста)

Файл: [`seq-uc3-view-cart.puml`](seq-uc3-view-cart.puml)

| Шаг | Источник | Получатель | Сообщение |
|-----|----------|------------|-----------|
| 1 | Покупатель | UI | запросить содержимое корзины |
| 2 | UI | CartController | `getCart()` |
| 3 | CartController | CartService | `getCart(customerId)` |
| 4 | CartService | CartRepository | `findByCustomerId(customerId)` |
| 5 | CartRepository | CartService | `cart : Cart` (не пуста) |
| 6 | CartService | CartController | `cart : Cart` |
| 7 | CartController | CartService | `getTotalPrice(customerId)` |
| 8 | CartService | CartRepository | `findByCustomerId(customerId)` |
| 9 | CartService | CartController | `totalPrice : BigDecimal` |
| 10 | CartController | UI | cart, totalPrice |
| 11 | UI | Покупатель | содержимое корзины и итоговая стоимость |

#### 4.1.6 UC3: Просмотр корзины — альтернатива 4а (корзина пуста)

Файл: [`seq-uc3-view-cart-empty.puml`](seq-uc3-view-cart-empty.puml)

| Шаг | Источник | Получатель | Сообщение |
|-----|----------|------------|-----------|
| 1 | Покупатель | UI | запросить содержимое корзины |
| 2 | UI | CartController | `getCart()` |
| 3 | CartController | CartService | `getCart(customerId)` |
| 4 | CartService | CartRepository | `findByCustomerId(customerId)` |
| 5 | CartRepository | CartService | `cart : Cart` (пуста) |
| 6 | CartService | CartController | `cart : Cart` (пустая) |
| 7 | CartController | UI | пустой результат |
| 8 | UI | Покупатель | «Корзина пуста» |

---

#### 4.1.7 UC4: Удаление книги из корзины — основной сценарий

Файл: [`seq-uc4-remove-success.puml`](seq-uc4-remove-success.puml)

| Шаг | Источник | Получатель | Сообщение |
|-----|----------|------------|-----------|
| 1 | Покупатель | UI | нажать «Удалить» (bookId) |
| 2 | UI | CartController | `removeFromCart(bookId)` |
| 3 | CartController | CartService | `removeBookFromCart(customerId, bookId)` |
| 4 | CartService | CartRepository | `findByCustomerId(customerId)` |
| 5 | CartRepository | CartService | `cart : Cart` |
| 6 | CartService | — | элемент найден и удалён |
| 7 | CartService | CartRepository | `save(cart)` |
| 8 | CartController | UI | успех |
| 9 | UI | Покупатель | обновлённое содержимое корзины |

#### 4.1.8 UC4: Удаление книги из корзины — альтернатива 3а (книга не найдена)

Файл: [`seq-uc4-remove-not-found.puml`](seq-uc4-remove-not-found.puml)

| Шаг | Источник | Получатель | Сообщение |
|-----|----------|------------|-----------|
| 1 | Покупатель | UI | нажать «Удалить» (bookId) |
| 2 | UI | CartController | `removeFromCart(bookId)` |
| 3 | CartController | CartService | `removeBookFromCart(customerId, bookId)` |
| 4 | CartService | CartRepository | `findByCustomerId(customerId)` |
| 5 | CartRepository | CartService | `cart : Cart` |
| 6 | CartService | — | элемент не найден → `BookNotInCartException` |
| 7 | CartController | UI | ошибка |
| 8 | UI | Покупатель | «Книга отсутствует в корзине» |

---

#### 4.1.9 UC5: Поиск книги по названию — основной сценарий (книги найдены)

Файл: [`seq-uc5-search-found.puml`](seq-uc5-search-found.puml)

| Шаг | Источник | Получатель | Сообщение |
|-----|----------|------------|-----------|
| 1 | Покупатель | UI | ввести ключевое слово, нажать «Найти» |
| 2 | UI | BookController | `searchBooks(keyword)` |
| 3 | BookController | BookService | `searchByTitle(keyword)` |
| 4 | BookService | BookRepository | `findByTitleContainingIgnoreCase(keyword)` |
| 5 | BookRepository | BookService | `books : List<Book>` (не пуст) |
| 6 | BookService | BookController | `books : List<Book>` |
| 7 | BookController | UI | `books : List<Book>` |
| 8 | UI | Покупатель | отобразить найденные книги |

#### 4.1.10 UC5: Поиск книги по названию — альтернатива 3а (ничего не найдено)

Файл: [`seq-uc5-search-not-found.puml`](seq-uc5-search-not-found.puml)

| Шаг | Источник | Получатель | Сообщение |
|-----|----------|------------|-----------|
| 1 | Покупатель | UI | ввести ключевое слово, нажать «Найти» |
| 2 | UI | BookController | `searchBooks(keyword)` |
| 3 | BookController | BookService | `searchByTitle(keyword)` |
| 4 | BookService | BookRepository | `findByTitleContainingIgnoreCase(keyword)` |
| 5 | BookRepository | BookService | `books : List<Book>` (пуст) |
| 6 | BookService | BookController | пустой список |
| 7 | BookController | UI | пустой список |
| 8 | UI | Покупатель | «По вашему запросу ничего не найдено» |

---

#### 4.1.11 UC6: Очистка корзины — основной сценарий

Файл: [`seq-uc6-clear-cart-success.puml`](seq-uc6-clear-cart-success.puml)

| Шаг | Источник | Получатель | Сообщение |
|-----|----------|------------|-----------|
| 1 | Покупатель | UI | нажать «Очистить корзину» |
| 2 | UI | CartController | `clearCart()` |
| 3 | CartController | CartService | `clearCart(customerId)` |
| 4 | CartService | CartRepository | `findByCustomerId(customerId)` |
| 5 | CartRepository | CartService | `cart : Cart` |
| 6 | CartService | — | корзина не пуста; удаляет все элементы |
| 7 | CartService | CartRepository | `save(cart)` |
| 8 | CartController | UI | успех |
| 9 | UI | Покупатель | «Корзина очищена» |

#### 4.1.12 UC6: Очистка корзины — альтернатива 3а (корзина уже пуста)

Файл: [`seq-uc6-clear-cart-empty.puml`](seq-uc6-clear-cart-empty.puml)

| Шаг | Источник | Получатель | Сообщение |
|-----|----------|------------|-----------|
| 1 | Покупатель | UI | нажать «Очистить корзину» |
| 2 | UI | CartController | `clearCart()` |
| 3 | CartController | CartService | `clearCart(customerId)` |
| 4 | CartService | CartRepository | `findByCustomerId(customerId)` |
| 5 | CartRepository | CartService | `cart : Cart` |
| 6 | CartService | — | корзина уже пуста → `CartEmptyException` |
| 7 | CartController | UI | ошибка |
| 8 | UI | Покупатель | «Корзина уже пуста» |
