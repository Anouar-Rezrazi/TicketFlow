package com.ticketflow.customerservice.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "customers")
public class Customer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String firstName;

    @Column(nullable = false)
    private String lastName;

    @Column(nullable = false, unique = true)
    private String email;

    private String phone;

    /** Keycloak user id ("sub" claim) of the account that owns this profile; null for older profiles. */
    @Column(unique = true, length = 64)
    private String keycloakId;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected Customer() {
        // required by JPA
    }

    public Customer(String firstName, String lastName, String email, String phone) {
        this.firstName = firstName;
        this.lastName = lastName;
        this.email = email;
        this.phone = phone;
    }

    public void update(String firstName, String lastName, String email, String phone) {
        this.firstName = firstName;
        this.lastName = lastName;
        this.email = email;
        this.phone = phone;
    }

    /** Binds this profile to a Keycloak account. A profile never changes owner. */
    public void linkTo(String keycloakId) {
        if (this.keycloakId != null && !this.keycloakId.equals(keycloakId)) {
            throw new IllegalStateException("Customer " + id + " already belongs to another account");
        }
        this.keycloakId = keycloakId;
    }

    public boolean isOwnedBy(String subject) {
        return keycloakId != null && keycloakId.equals(subject);
    }

    public Long getId() { return id; }
    public String getFirstName() { return firstName; }
    public String getLastName() { return lastName; }
    public String getEmail() { return email; }
    public String getPhone() { return phone; }
    public Instant getCreatedAt() { return createdAt; }
    public String getKeycloakId() { return keycloakId; }
}
