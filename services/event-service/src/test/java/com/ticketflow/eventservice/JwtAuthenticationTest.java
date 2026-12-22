package com.ticketflow.eventservice;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ticketflow.eventservice.config.SecurityConfig;
import com.ticketflow.eventservice.controllers.EventController;
import com.ticketflow.eventservice.entities.Event;
import com.ticketflow.eventservice.service.EventService;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import java.util.List;

@WebMvcTest(EventController.class)
@Import(SecurityConfig.class)
class JwtAuthenticationTest {

    private static final JwtTestSupport JWT = JwtTestSupport.start();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EventService eventService;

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
        Event event = new Event("Concert", "Live", "Casablanca",
                Instant.now().plusSeconds(3600), BigDecimal.valueOf(150), 100);
        when(eventService.get(1L)).thenReturn(event);

        mockMvc.perform(get("/api/v1/events/admin/1")
                        .header("Authorization", "Bearer " + JWT.validToken()))
                .andExpect(status().isOk());
    }

    @Test
    void rejectsWrongRole() throws Exception {
        mockMvc.perform(get("/api/v1/events/admin/1")
                        .header("Authorization", "Bearer " + JWT.validToken("CUSTOMER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void rejectsValidJwtWithoutRealmRoles() throws Exception {
        mockMvc.perform(get("/api/v1/events/admin/1")
                        .header("Authorization", "Bearer " + JWT.noRolesToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminGetsManagementAccess() throws Exception {
        Event event = event();
        when(eventService.get(1L)).thenReturn(event);

        mockMvc.perform(get("/api/v1/events/admin/1")
                        .header("Authorization", "Bearer " + JWT.validToken("ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void publicBrowsingDoesNotRequireJwt() throws Exception {
        when(eventService.searchPublished("", "", 0, 20)).thenReturn(Page.empty());
        when(eventService.listPublishedVenues()).thenReturn(List.of("Casablanca"));
        when(eventService.getPublic(1L)).thenReturn(event());

        mockMvc.perform(get("/api/v1/events")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/events/")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/events/venues")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/events/1")).andExpect(status().isOk());
    }

    @Test
    void rejectsMissingJwt() throws Exception {
        mockMvc.perform(get("/api/v1/events/admin/1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsMalformedJwt() throws Exception {
        mockMvc.perform(get("/api/v1/events/admin/1")
                        .header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsExpiredJwt() throws Exception {
        mockMvc.perform(get("/api/v1/events/admin/1")
                        .header("Authorization", "Bearer " + JWT.expiredToken()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsJwtWithWrongAudience() throws Exception {
        mockMvc.perform(get("/api/v1/events/admin/1")
                        .header("Authorization", "Bearer " + JWT.wrongAudienceToken()))
                .andExpect(status().isUnauthorized());
    }

    private static Event event() {
        return new Event("Concert", "Live", "Casablanca",
                java.time.Instant.now().plusSeconds(3600),
                java.math.BigDecimal.valueOf(150), 100);
    }
}
