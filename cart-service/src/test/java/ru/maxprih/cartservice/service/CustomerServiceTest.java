package ru.maxprih.cartservice.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.maxprih.cartservice.exception.CustomerNotFoundException;
import ru.maxprih.cartservice.model.Customer;
import ru.maxprih.cartservice.repository.CustomerRepository;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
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
    void getOrCreateCustomer_returnsExistingCustomer() {
        var existing = new Customer(1L, "kc-id-1", "Ivan", "ivan@example.com");
        when(customerRepository.insertIfAbsent("kc-id-1", "Ivan", "ivan@example.com")).thenReturn(0);
        when(customerRepository.findByKeycloakId("kc-id-1")).thenReturn(Optional.of(existing));

        Customer result = customerService.getOrCreateCustomer("kc-id-1", "Ivan", "ivan@example.com");

        assertThat(result.getId()).isEqualTo(1L);
        verify(customerRepository, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void getOrCreateCustomer_createsNewCustomer() {
        var saved = new Customer(1L, "kc-new", "New User", "new@example.com");
        when(customerRepository.insertIfAbsent("kc-new", "New User", "new@example.com")).thenReturn(1);
        when(customerRepository.findByKeycloakId("kc-new")).thenReturn(Optional.of(saved));

        Customer result = customerService.getOrCreateCustomer("kc-new", "New User", "new@example.com");

        assertThat(result.getId()).isEqualTo(1L);
        assertThat(result.getKeycloakId()).isEqualTo("kc-new");
        verify(customerRepository).insertIfAbsent("kc-new", "New User", "new@example.com");
    }

    @Test
    void getOrCreateCustomer_fillsMissingNameAndEmail() {
        var saved = new Customer(1L, "kc-new", "User", "kc-new@bookstore.local");
        when(customerRepository.insertIfAbsent("kc-new", "User", "kc-new@bookstore.local")).thenReturn(1);
        when(customerRepository.findByKeycloakId("kc-new")).thenReturn(Optional.of(saved));

        Customer result = customerService.getOrCreateCustomer("kc-new", null, null);

        assertThat(result.getName()).isEqualTo("User");
        assertThat(result.getEmail()).isEqualTo("kc-new@bookstore.local");
    }
}
