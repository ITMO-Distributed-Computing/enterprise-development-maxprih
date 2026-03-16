package ru.maxprih.bookstore.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import ru.maxprih.bookstore.assembler.BookModelAssembler;
import ru.maxprih.bookstore.config.SecurityConfig;
import ru.maxprih.bookstore.dto.BookRequest;
import ru.maxprih.bookstore.dto.BookResponse;
import ru.maxprih.bookstore.exception.BookNotFoundException;
import ru.maxprih.bookstore.model.Book;
import ru.maxprih.bookstore.service.BookService;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(BookController.class)
@Import({BookModelAssembler.class, SecurityConfig.class})
class BookControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private BookService bookService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void getAllBooks_returnsBooks() throws Exception {
        var books = List.of(
                new Book(1L, "Book One", "Author A", BigDecimal.valueOf(100)),
                new Book(2L, "Book Two", "Author B", BigDecimal.valueOf(200))
        );
        when(bookService.findAll()).thenReturn(books);

        mockMvc.perform(get("/api/books"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.bookResponseList", hasSize(2)))
                .andExpect(jsonPath("$._embedded.bookResponseList[0].title").value("Book One"))
                .andExpect(jsonPath("$._embedded.bookResponseList[0]._links.self.href").exists())
                .andExpect(jsonPath("$._links.self.href").exists());
    }

    @Test
    void getAllBooks_returnsEmptyCollection() throws Exception {
        when(bookService.findAll()).thenReturn(Collections.emptyList());

        mockMvc.perform(get("/api/books"))
                .andExpect(status().isOk());
    }

    @Test
    void getBook_returnsBook() throws Exception {
        var book = new Book(1L, "Book One", "Author A", BigDecimal.valueOf(100));
        when(bookService.findById(1L)).thenReturn(book);

        mockMvc.perform(get("/api/books/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Book One"))
                .andExpect(jsonPath("$.author").value("Author A"))
                .andExpect(jsonPath("$.price").value(100))
                .andExpect(jsonPath("$._links.self.href").exists())
                .andExpect(jsonPath("$._links.books.href").exists());
    }

    @Test
    void getBook_returns404WhenNotFound() throws Exception {
        when(bookService.findById(99L)).thenThrow(new BookNotFoundException(99L));

        mockMvc.perform(get("/api/books/99"))
                .andExpect(status().isNotFound());
    }

    @Test
    void createBook_withAdminRole_returns201() throws Exception {
        var request = new BookRequest("New Book", "New Author", BigDecimal.valueOf(500));
        var created = new Book(1L, "New Book", "New Author", BigDecimal.valueOf(500));
        when(bookService.create(any(BookRequest.class))).thenReturn(created);

        mockMvc.perform(post("/api/books")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_admin")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("New Book"))
                .andExpect(jsonPath("$._links.self.href").exists());
    }

    @Test
    void createBook_withoutAuth_returns401() throws Exception {
        var request = new BookRequest("New Book", "New Author", BigDecimal.valueOf(500));

        mockMvc.perform(post("/api/books")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createBook_withUserRole_returns403() throws Exception {
        var request = new BookRequest("New Book", "New Author", BigDecimal.valueOf(500));

        mockMvc.perform(post("/api/books")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_user")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    @Test
    void createBook_withInvalidBody_returns400() throws Exception {
        var request = new BookRequest("", "", null);

        mockMvc.perform(post("/api/books")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_admin")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateBook_withAdminRole_returnsUpdated() throws Exception {
        var request = new BookRequest("Updated", "Updated Author", BigDecimal.valueOf(999));
        var updated = new Book(1L, "Updated", "Updated Author", BigDecimal.valueOf(999));
        when(bookService.update(eq(1L), any(BookRequest.class))).thenReturn(updated);

        mockMvc.perform(put("/api/books/1")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_admin")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Updated"));
    }

    @Test
    void deleteBook_withAdminRole_returns204() throws Exception {
        doNothing().when(bookService).delete(1L);

        mockMvc.perform(delete("/api/books/1")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_admin"))))
                .andExpect(status().isNoContent());
    }

    @Test
    void deleteBook_notFound_returns404() throws Exception {
        doThrow(new BookNotFoundException(99L)).when(bookService).delete(99L);

        mockMvc.perform(delete("/api/books/99")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_admin"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void searchBooks_returnsMatchingBooks() throws Exception {
        var books = List.of(new Book(1L, "Java Programming", "Author", BigDecimal.valueOf(100)));
        when(bookService.searchByTitle("java")).thenReturn(books);

        mockMvc.perform(get("/api/books/search").param("title", "java"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.bookResponseList", hasSize(1)))
                .andExpect(jsonPath("$._embedded.bookResponseList[0].title").value("Java Programming"));
    }

    @Test
    void getBooksByIds_returnsBatch() throws Exception {
        var responses = List.of(
                new BookResponse(1L, "Book One", "Author A", BigDecimal.valueOf(100)),
                new BookResponse(2L, "Book Two", "Author B", BigDecimal.valueOf(200))
        );
        when(bookService.findByIdsAsResponses(List.of(1L, 2L))).thenReturn(responses);

        mockMvc.perform(get("/api/books/batch").param("ids", "1", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].title").value("Book One"));
    }
}
