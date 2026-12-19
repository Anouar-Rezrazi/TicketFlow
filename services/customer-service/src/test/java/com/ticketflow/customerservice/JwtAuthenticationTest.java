package com.ticketflow.customerservice;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ticketflow.customerservice.config.SecurityConfig;
import com.ticketflow.customerservice.controllers.InstanceController;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(InstanceController.class)
@Import(SecurityConfig.class)
class JwtAuthenticationTest {

    private static final JwtTestSupport JWT = JwtTestSupport.start();

    @Autowired
    private MockMvc mockMvc;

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
        mockMvc.perform(get("/api/v1/customers/whoami")
                        .header("Authorization", "Bearer " + JWT.validToken()))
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

}
