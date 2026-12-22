package com.ticketflow.customerservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ticketflow.customerservice.dto.CustomerRequest;
import com.ticketflow.customerservice.entities.Customer;
import com.ticketflow.customerservice.exceptions.CustomerNotFoundException;
import com.ticketflow.customerservice.exceptions.DuplicateEmailException;
import com.ticketflow.customerservice.repos.CustomerRepo;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CustomerServiceTest {

    @Mock
    CustomerRepo repo;

    @InjectMocks
    CustomerService service;

    private final CustomerRequest request =
            new CustomerRequest("John", "Doe", "  John@Example.com ", "+212600000000");

    private final Caller alice = new Caller("alice-sub", "john@example.com", true, false);

    @Test
    void createNormalizesEmailAndLinksTheProfileToTheAccount() {
        when(repo.findByKeycloakId("alice-sub")).thenReturn(Optional.empty());
        when(repo.findByEmail("john@example.com")).thenReturn(Optional.empty());
        when(repo.save(any(Customer.class))).thenAnswer(inv -> inv.getArgument(0));

        CustomerService.Registration registration = service.createFor(alice, request);

        assertThat(registration.created()).isTrue();
        assertThat(registration.customer().getEmail()).isEqualTo("john@example.com");
        assertThat(registration.customer().getKeycloakId()).isEqualTo("alice-sub");
    }

    @Test
    void createRejectsAnEmailOwnedByAnotherAccount() {
        Customer someoneElse = new Customer("Jane", "Doe", "john@example.com", null);
        someoneElse.linkTo("bob-sub");
        when(repo.findByKeycloakId("alice-sub")).thenReturn(Optional.empty());
        when(repo.findByEmail("john@example.com")).thenReturn(Optional.of(someoneElse));

        assertThatThrownBy(() -> service.createFor(alice, request))
                .isInstanceOf(DuplicateEmailException.class);
        verify(repo, never()).save(any());
        assertThat(someoneElse.getKeycloakId()).isEqualTo("bob-sub");
    }

    @Test
    void aProfileOfAnotherAccountLooksLikeItDoesNotExist() {
        Customer bobs = new Customer("Bob", "Doe", "bob@example.com", null);
        bobs.linkTo("bob-sub");
        when(repo.findById(7L)).thenReturn(Optional.of(bobs));

        assertThatThrownBy(() -> service.getFor(7L, alice)).isInstanceOf(CustomerNotFoundException.class);
        assertThat(service.getFor(7L, new Caller("admin-sub", null, false, true))).isSameAs(bobs);
    }

    @Test
    void getThrowsWhenCustomerDoesNotExist() {
        when(repo.findById(42L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(42L))
                .isInstanceOf(CustomerNotFoundException.class);
    }
}
