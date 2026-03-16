package ru.maxprih.cartservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import ru.maxprih.cartservice.dto.BookDto;

import java.util.List;

@FeignClient(name = "book-service", path = "/api/books")
public interface BookServiceClient {

    @GetMapping("/{id}")
    BookDto getBook(@PathVariable Long id);

    @GetMapping("/batch")
    List<BookDto> getBooksByIds(@RequestParam("ids") List<Long> ids);
}
