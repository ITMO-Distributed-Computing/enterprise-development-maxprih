package ru.maxprih.bookstore.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.maxprih.bookstore.exception.CustomerNotFoundException;
import ru.maxprih.bookstore.model.Customer;
import ru.maxprih.bookstore.repository.CustomerRepository;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomerServiceTest {

    @Mock
    private CustomerRepository customerRepository;

    @InjectMocks
    private CustomerService customerService;

    @Test
    void findById_returnsCustomer() {
        var customer = new Customer(1L, "kc-id-1", "Ivan", "ivan@example.com");
        when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));

        Customer result = customerService.findById(1L);

        assertThat(result.getName()).isEqualTo("Ivan");
        assertThat(result.getEmail()).isEqualTo("ivan@example.com");
    }

    @Test
    void findById_throwsWhenNotFound() {
        when(customerRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> customerService.findById(99L))
                .isInstanceOf(CustomerNotFoundException.class)
                .hasMessageContaining("99");
    }

    @Test
    void findByKeycloakId_returnsCustomer() {
        var customer = new Customer(1L, "kc-id-1", "Ivan", "ivan@example.com");
        when(customerRepository.findByKeycloakId("kc-id-1")).thenReturn(Optional.of(customer));

        Customer result = customerService.findByKeycloakId("kc-id-1");

        assertThat(result.getKeycloakId()).isEqualTo("kc-id-1");
        assertThat(result.getName()).isEqualTo("Ivan");
    }

    @Test
    void findByKeycloakId_throwsWhenNotFound() {
        when(customerRepository.findByKeycloakId("nonexistent")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> customerService.findByKeycloakId("nonexistent"))
                .isInstanceOf(CustomerNotFoundException.class)
                .hasMessageContaining("nonexistent");
    }

    @Test
    void createCustomer_savesAndReturnsCustomer() {
        var saved = new Customer(1L, "kc-new", "New User", "new@example.com");
        when(customerRepository.save(any(Customer.class))).thenReturn(saved);

        Customer result = customerService.createCustomer("kc-new", "New User", "new@example.com");

        assertThat(result.getId()).isEqualTo(1L);
        assertThat(result.getKeycloakId()).isEqualTo("kc-new");
        assertThat(result.getName()).isEqualTo("New User");
        verify(customerRepository).save(any(Customer.class));
    }
}
