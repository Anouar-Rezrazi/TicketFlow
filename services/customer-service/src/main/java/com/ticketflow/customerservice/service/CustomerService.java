package com.ticketflow.customerservice.service;

import com.ticketflow.customerservice.dto.CustomerRequest;
import com.ticketflow.customerservice.entities.Customer;
import com.ticketflow.customerservice.exceptions.CustomerNotFoundException;
import com.ticketflow.customerservice.exceptions.DuplicateEmailException;
import com.ticketflow.customerservice.exceptions.NoProfileException;
import com.ticketflow.customerservice.exceptions.ProfileAlreadyExistsException;
import com.ticketflow.customerservice.repos.CustomerRepo;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer profiles, each owned by one Keycloak account (step-10).
 *
 * <p>Ownership rule: a customer reads and changes only the profile linked to their own account;
 * an administrator can read and change any profile. A profile that belongs to someone else is
 * reported as not found (404), so its existence is not revealed.
 */
@Service
@Transactional
public class CustomerService {

    private final CustomerRepo repo;

    public CustomerService(CustomerRepo repo) {
        this.repo = repo;
    }

    /** The result of {@link #createFor}: {@code created} is false when an older profile was linked instead. */
    public record Registration(Customer customer, boolean created) {
    }

    /**
     * Creates the caller's profile and links it to their account.
     * <ul>
     *   <li>An account has at most one profile: 409 if it already has one.</li>
     *   <li>A profile created before step-10 (no account) with the same email is <b>linked</b> instead of
     *       duplicated, but only when Keycloak has verified that this email belongs to the caller.
     *       Otherwise anyone could take over a profile by typing its email.</li>
     * </ul>
     */
    public Registration createFor(Caller caller, CustomerRequest request) {
        repo.findByKeycloakId(caller.subject()).ifPresent(existing -> {
            throw new ProfileAlreadyExistsException(existing.getId());
        });
        String email = normalize(request.email());
        Optional<Customer> sameEmail = repo.findByEmail(email);
        if (sameEmail.isPresent()) {
            Customer existing = sameEmail.get();
            boolean claimable = existing.getKeycloakId() == null
                    && caller.emailVerified()
                    && caller.email() != null
                    && normalize(caller.email()).equals(email);
            if (!claimable) {
                throw new DuplicateEmailException(email);
            }
            existing.linkTo(caller.subject());
            existing.update(request.firstName(), request.lastName(), email, request.phone());
            return new Registration(existing, false);
        }
        Customer customer = new Customer(request.firstName(), request.lastName(), email, request.phone());
        customer.linkTo(caller.subject());
        return new Registration(repo.save(customer), true);
    }

    /** The caller's own profile. */
    @Transactional(readOnly = true)
    public Customer me(Caller caller) {
        return repo.findByKeycloakId(caller.subject()).orElseThrow(NoProfileException::new);
    }

    public Customer updateMe(Caller caller, CustomerRequest request) {
        return apply(me(caller), request);
    }

    /** One profile, if the caller owns it or is an administrator. */
    @Transactional(readOnly = true)
    public Customer getFor(Long id, Caller caller) {
        Customer customer = get(id);
        if (!caller.admin() && !customer.isOwnedBy(caller.subject())) {
            throw new CustomerNotFoundException(id); // do not reveal that it exists
        }
        return customer;
    }

    public Customer updateFor(Long id, CustomerRequest request, Caller caller) {
        return apply(getFor(id, caller), request);
    }

    @Transactional(readOnly = true)
    public Customer get(Long id) {
        return repo.findById(id).orElseThrow(() -> new CustomerNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public Page<Customer> list(int page, int size) {
        return repo.findAll(PageRequest.of(page, size, Sort.by("id")));
    }

    public void delete(Long id) {
        repo.delete(get(id));
    }

    private Customer apply(Customer customer, CustomerRequest request) {
        String email = normalize(request.email());
        if (!customer.getEmail().equals(email) && repo.existsByEmail(email)) {
            throw new DuplicateEmailException(email);
        }
        customer.update(request.firstName(), request.lastName(), email, request.phone());
        return customer;
    }

    private String normalize(String email) {
        return email.trim().toLowerCase();
    }
}
