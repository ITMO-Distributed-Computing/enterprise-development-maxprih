package ru.maxprih.bookstore.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.maxprih.bookstore.exception.CustomerNotFoundException;
import ru.maxprih.bookstore.model.Customer;
import ru.maxprih.bookstore.repository.CustomerRepository;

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
    public Customer createCustomer(String keycloakId, String name, String email) {
        var customer = new Customer();
        customer.setKeycloakId(keycloakId);
        customer.setName(name);
        customer.setEmail(email);
        return customerRepository.save(customer);
    }
}
