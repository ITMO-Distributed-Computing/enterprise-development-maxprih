package ru.maxprih.cartservice.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.maxprih.cartservice.exception.CustomerNotFoundException;
import ru.maxprih.cartservice.model.Customer;
import ru.maxprih.cartservice.repository.CustomerRepository;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CustomerService {

    private final CustomerRepository customerRepository;

    public Customer findById(Long id) {
        return customerRepository.findById(id)
                .orElseThrow(() -> new CustomerNotFoundException(id));
    }

    public Customer findByKeycloakId(String keycloakId) {
        return customerRepository.findByKeycloakId(keycloakId)
                .orElseThrow(() -> new CustomerNotFoundException(keycloakId));
    }

    @Transactional
    public Customer getOrCreateCustomer(String keycloakId, String name, String email) {
        String resolvedName = name != null ? name : "User";
        String resolvedEmail = email != null ? email : keycloakId + "@bookstore.local";
        customerRepository.insertIfAbsent(keycloakId, resolvedName, resolvedEmail);
        return customerRepository.findByKeycloakId(keycloakId)
                .orElseThrow(() -> new CustomerNotFoundException(keycloakId));
    }
}
