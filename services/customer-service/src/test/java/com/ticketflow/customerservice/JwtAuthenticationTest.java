package com.ticketflow.customerservice;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ticketflow.customerservice.config.SecurityConfig;
import com.ticketflow.customerservice.controllers.CustomerController;
import com.ticketflow.customerservice.controllers.InstanceController;
import com.ticketflow.customerservice.dto.CustomerRequest;
import com.ticketflow.customerservice.entities.Customer;
import com.ticketflow.customerservice.service.Caller;
import com.ticketflow.customerservice.service.CustomerService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({CustomerController.class, InstanceController.class})
@Import(SecurityConfig.class)
class JwtAuthenticationTest {

    private static final JwtTestSupport JWT = JwtTestSupport.start();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CustomerService customerService;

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

    @Test
    void acceptsValidJwt() throws Exception {
        when(customerService.getFor(eq(1L), any(Caller.class))).thenReturn(customer());

        mockMvc.perform(get("/api/v1/customers/1")
                        .header("Authorization", "Bearer " + JWT.validToken()))
                .andExpect(status().isOk());
    }

    @Test
    void rejectsWrongRole() throws Exception {
        mockMvc.perform(get("/api/v1/customers/1")
                        .header("Authorization", "Bearer " + JWT.validToken("ORGANIZER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void rejectsValidJwtWithoutRealmRoles() throws Exception {
        mockMvc.perform(get("/api/v1/customers/1")
                        .header("Authorization", "Bearer " + JWT.noRolesToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminGetsCustomerAccess() throws Exception {
        when(customerService.getFor(eq(1L), any(Caller.class))).thenReturn(customer());

        mockMvc.perform(get("/api/v1/customers/1")
                        .header("Authorization", "Bearer " + JWT.validToken("ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void customerCanUpdateCustomer() throws Exception {
        when(customerService.updateFor(anyLong(), any(CustomerRequest.class), any(Caller.class))).thenReturn(customer());

        mockMvc.perform(put("/api/v1/customers/1")
                        .header("Authorization", "Bearer " + JWT.validToken("CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName":"John","lastName":"Doe","email":"john@example.com","phone":"+212600000000"}
                                """))
                .andExpect(status().isOk());
    }

    @Test
    void adminCanUpdateCustomer() throws Exception {
        when(customerService.updateFor(anyLong(), any(CustomerRequest.class), any(Caller.class))).thenReturn(customer());

        mockMvc.perform(put("/api/v1/customers/1")
                        .header("Authorization", "Bearer " + JWT.validToken("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName":"John","lastName":"Doe","email":"john@example.com","phone":"+212600000000"}
                                """))
                .andExpect(status().isOk());
    }

    @Test
    void customerCannotDeleteCustomer() throws Exception {
        mockMvc.perform(delete("/api/v1/customers/1")
                        .header("Authorization", "Bearer " + JWT.validToken("CUSTOMER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanDeleteCustomer() throws Exception {
        mockMvc.perform(delete("/api/v1/customers/1")
                        .header("Authorization", "Bearer " + JWT.validToken("ADMIN")))
                .andExpect(status().isNoContent());
    }

    @Test
    void adminCanListCustomers() throws Exception {
        when(customerService.list(0, 20)).thenReturn(Page.empty());

        mockMvc.perform(get("/api/v1/customers")
                        .header("Authorization", "Bearer " + JWT.validToken("ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void customerCannotListCustomers() throws Exception {
        mockMvc.perform(get("/api/v1/customers")
                        .header("Authorization", "Bearer " + JWT.validToken("CUSTOMER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void registrationRequiresSigningIn() throws Exception {
        mockMvc.perform(post("/api/v1/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName":"John","lastName":"Doe","email":"john@example.com","phone":"+212600000000"}
                                """))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void organizerCannotCreateACustomerProfile() throws Exception {
        mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + JWT.validToken("ORGANIZER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName":"John","lastName":"Doe","email":"john@example.com","phone":"+212600000000"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerCanReadTheirOwnProfile() throws Exception {
        when(customerService.me(any(Caller.class))).thenReturn(customer());

        mockMvc.perform(get("/api/v1/customers/me")
                        .header("Authorization", "Bearer " + JWT.validToken("CUSTOMER")))
                .andExpect(status().isOk());
    }

    @Test
    void customerCanRegister() throws Exception {
        when(customerService.createFor(any(Caller.class), any(CustomerRequest.class)))
                .thenReturn(new CustomerService.Registration(customer(), true));

        mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + JWT.validToken("CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName":"John","lastName":"Doe","email":"john@example.com","phone":"+212600000000"}
                                """))
                .andExpect(status().isCreated());
    }

    @Test
    void diagnosticEndpointAcceptsAuthenticatedJwtWithoutRoles() throws Exception {
        mockMvc.perform(get("/api/v1/customers/whoami")
                        .header("Authorization", "Bearer " + JWT.noRolesToken()))
                .andExpect(status().isOk());
    }

    @Test
    void customerCanAccessWhoami() throws Exception {
        mockMvc.perform(get("/api/v1/customers/whoami")
                        .header("Authorization", "Bearer " + JWT.validToken("CUSTOMER")))
                .andExpect(status().isOk());
    }

    @Test
    void rejectsMissingJwt() throws Exception {
        mockMvc.perform(get("/api/v1/customers/whoami"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsMalformedJwt() throws Exception {
        mockMvc.perform(get("/api/v1/customers/whoami")
                        .header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsExpiredJwt() throws Exception {
        mockMvc.perform(get("/api/v1/customers/whoami")
                        .header("Authorization", "Bearer " + JWT.expiredToken()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsJwtWithWrongAudience() throws Exception {
        mockMvc.perform(get("/api/v1/customers/whoami")
                        .header("Authorization", "Bearer " + JWT.wrongAudienceToken()))
                .andExpect(status().isUnauthorized());
    }

    private static Customer customer() {
        Customer customer = new Customer(
                "John", "Doe", "john@example.com", "+212600000000");
        ReflectionTestUtils.setField(customer, "id", 1L);
        return customer;
    }

}
