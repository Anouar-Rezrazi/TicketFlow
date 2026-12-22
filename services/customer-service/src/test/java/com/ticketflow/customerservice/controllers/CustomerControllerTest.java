package com.ticketflow.customerservice.controllers;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.ticketflow.customerservice.JwtTestSupport;
import com.ticketflow.customerservice.PostgresTestcontainersConfiguration;
import com.ticketflow.customerservice.entities.Customer;
import com.ticketflow.customerservice.repos.CustomerRepo;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Profiles bound to Keycloak accounts (step-10), against a real (throwaway) PostgreSQL. */
@Import(PostgresTestcontainersConfiguration.class)
@SpringBootTest(properties = "eureka.client.enabled=false")
@AutoConfigureMockMvc
class CustomerControllerTest {

    private static final JwtTestSupport JWT = JwtTestSupport.start();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    CustomerRepo repo;

    @DynamicPropertySource
    static void jwtProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri", JWT::jwkSetUri);
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> JwtTestSupport.ISSUER);
        registry.add("ticketflow.security.jwt.audience", () -> JwtTestSupport.AUDIENCE);
    }

    @AfterAll
    static void stopJwtServer() {
        JWT.stop();
    }

    /** A Keycloak account: its id (sub) and email, as they appear in its access token. */
    private record Account(String sub, String email, boolean verified, String role) {
        static Account customer() {
            String sub = UUID.randomUUID().toString();
            return new Account(sub, sub + "@example.com", true, "CUSTOMER");
        }

        static Account admin() {
            String sub = UUID.randomUUID().toString();
            return new Account(sub, sub + "@example.com", true, "ADMIN");
        }

        MockHttpServletRequestBuilder sign(MockHttpServletRequestBuilder request) {
            return request.header("Authorization", "Bearer " + JWT.tokenFor(sub, email, verified, role));
        }
    }

    private static String body(String email) {
        return """
                {"firstName":"John","lastName":"Doe","email":"%s","phone":"+212600000000"}
                """.formatted(email);
    }

    private static String body(String firstName, String email) {
        return """
                {"firstName":"%s","lastName":"Doe","email":"%s"}
                """.formatted(firstName, email);
    }

    /** Creates the account's profile and returns its id. */
    private long register(Account account) throws Exception {
        String json = mockMvc.perform(account.sign(post("/api/v1/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(account.email()))))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    @Test
    void aProfileBelongsToTheAccountThatCreatedIt() throws Exception {
        Account alice = Account.customer();
        long id = register(alice);

        mockMvc.perform(alice.sign(get("/api/v1/customers/me")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.email").value(alice.email()));
        mockMvc.perform(alice.sign(get("/api/v1/customers/{id}", id)))
                .andExpect(status().isOk());
        mockMvc.perform(alice.sign(put("/api/v1/customers/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("Alice", alice.email()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Alice"));
    }

    @Test
    void anotherCustomerCannotReadOrChangeIt() throws Exception {
        Account alice = Account.customer();
        Account bob = Account.customer();
        long id = register(alice);

        // 404, not 403: bob must not even learn that profile `id` exists.
        mockMvc.perform(bob.sign(get("/api/v1/customers/{id}", id)))
                .andExpect(status().isNotFound());
        mockMvc.perform(bob.sign(put("/api/v1/customers/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("Mallory", alice.email()))))
                .andExpect(status().isNotFound());
        mockMvc.perform(alice.sign(get("/api/v1/customers/me")))
                .andExpect(jsonPath("$.firstName").value("John"));
    }

    @Test
    void anAdministratorCanReadChangeAndDeleteAnyProfile() throws Exception {
        Account alice = Account.customer();
        Account admin = Account.admin();
        long id = register(alice);

        mockMvc.perform(admin.sign(get("/api/v1/customers/{id}", id)))
                .andExpect(status().isOk());
        mockMvc.perform(admin.sign(put("/api/v1/customers/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("Edited", alice.email()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Edited"));
        mockMvc.perform(admin.sign(delete("/api/v1/customers/{id}", id)))
                .andExpect(status().isNoContent());
        mockMvc.perform(alice.sign(get("/api/v1/customers/me")))
                .andExpect(status().isNotFound());
    }

    @Test
    void anAccountHasOneProfile() throws Exception {
        Account alice = Account.customer();
        register(alice);

        mockMvc.perform(alice.sign(post("/api/v1/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(UUID.randomUUID() + "@example.com"))))
                .andExpect(status().isConflict());
    }

    @Test
    void meIs404BeforeTheProfileIsCreated() throws Exception {
        mockMvc.perform(Account.customer().sign(get("/api/v1/customers/me")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("No customer profile is linked to this account yet"));
    }

    @Test
    void creatingAProfileRequiresSigningIn() throws Exception {
        mockMvc.perform(post("/api/v1/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(UUID.randomUUID() + "@example.com")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void anOlderProfileIsLinkedOnlyWhenKeycloakVerifiedItsEmail() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        Customer older = repo.save(new Customer("Old", "Profile", email, null)); // created before step-10
        String sub = UUID.randomUUID().toString();

        Account unverified = new Account(sub, email, false, "CUSTOMER");
        mockMvc.perform(unverified.sign(post("/api/v1/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(email))))
                .andExpect(status().isConflict());

        Account stranger = Account.customer(); // verified, but for another email
        mockMvc.perform(stranger.sign(post("/api/v1/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(email))))
                .andExpect(status().isConflict());

        Account owner = new Account(sub, email, true, "CUSTOMER");
        mockMvc.perform(owner.sign(post("/api/v1/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(email))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(older.getId()));
        mockMvc.perform(owner.sign(get("/api/v1/customers/me")))
                .andExpect(jsonPath("$.id").value(older.getId()));
    }

    @Test
    void rejectsInvalidEmail() throws Exception {
        mockMvc.perform(Account.customer().sign(post("/api/v1/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("not-an-email"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsAnEmailAlreadyUsedByAnotherAccount() throws Exception {
        Account alice = Account.customer();
        register(alice);

        mockMvc.perform(Account.customer().sign(post("/api/v1/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(alice.email()))))
                .andExpect(status().isConflict());
    }

    @Test
    void listIsPaginatedAndBounded() throws Exception {
        register(Account.customer());
        register(Account.customer());
        Account admin = Account.admin();

        mockMvc.perform(admin.sign(get("/api/v1/customers").param("size", "1").param("page", "1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(1));
        mockMvc.perform(admin.sign(get("/api/v1/customers").param("size", "101")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void publishesItsOpenApiContract() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.version").value("v1"))
                .andExpect(jsonPath("$.paths['/api/v1/customers'].get.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/customers'].post.responses['201'].content").exists())
                .andExpect(jsonPath("$.paths['/api/v1/customers/me'].get").exists());
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }
}
