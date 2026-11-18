package ru.maxprih.cartservice.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ru.maxprih.cartservice.model.Customer;

import java.util.Optional;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

    Optional<Customer> findByKeycloakId(String keycloakId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO customers (keycloak_id, name, email)
            VALUES (:keycloakId, :name, :email)
            ON CONFLICT (keycloak_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("keycloakId") String keycloakId,
                       @Param("name") String name,
                       @Param("email") String email);
}
