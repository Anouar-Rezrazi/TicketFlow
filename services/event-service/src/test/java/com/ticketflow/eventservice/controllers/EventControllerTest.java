package com.ticketflow.eventservice.controllers;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ticketflow.eventservice.JwtTestSupport;
import com.ticketflow.eventservice.PostgresTestcontainersConfiguration;
import java.net.URI;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@Import(PostgresTestcontainersConfiguration.class)
@SpringBootTest(properties = "eureka.client.enabled=false")
@AutoConfigureMockMvc
class EventControllerTest {

    private static final JwtTestSupport JWT = JwtTestSupport.start();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    /** The API refuses past dates, so time travel is done in the database. */
    private void moveToThePast(String id) {
        jdbc.update("update events set starts_at = now() - interval '1 hour' where id = ?", Long.parseLong(id));
    }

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

    private static String body(String title, Instant startsAt, int capacity) {
        return """
                {"title":"%s","description":"Live","venue":"Casablanca","startsAt":"%s","price":150.00,"capacity":%d}
                """.formatted(title, startsAt, capacity);
    }

    private static String body(String title, int capacity) {
        return body(title, Instant.now().plus(30, ChronoUnit.DAYS), capacity);
    }

    private static String uniqueTitle(String prefix) {
        return prefix + "-" + UUID.randomUUID();
    }

    private static MockHttpServletRequestBuilder authenticated(MockHttpServletRequestBuilder request) {
        return request.header("Authorization", "Bearer " + JWT.validToken());
    }

    /** Creates a DRAFT event and returns its id, read from the Location header. */
    private String createEvent(String title, int capacity) throws Exception {
        String location = mockMvc.perform(authenticated(post("/api/v1/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(title, capacity))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");
        return location.substring(location.lastIndexOf('/') + 1);
    }

    @Test
    void createReturns201WithLocationAndADraft() throws Exception {
        mockMvc.perform(authenticated(post("/api/v1/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(uniqueTitle("concert"), 100))))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.capacity").value(100));
    }

    @Test
    void rejectsABlankTitleAndAZeroCapacity() throws Exception {
        mockMvc.perform(authenticated(post("/api/v1/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("", 0))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsAStartDateInThePast() throws Exception {
        mockMvc.perform(authenticated(post("/api/v1/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(uniqueTitle("old"), Instant.now().minus(1, ChronoUnit.DAYS), 100))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theCatalogListsOnlyPublishedEvents() throws Exception {
        String draftTitle = uniqueTitle("draft");
        String publishedTitle = uniqueTitle("published");
        createEvent(draftTitle, 100);
        String publishedId = createEvent(publishedTitle, 100);
        mockMvc.perform(authenticated(post("/api/v1/events/{id}/publish", publishedId)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/events").param("q", publishedTitle.toUpperCase()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].title").value(publishedTitle));
        mockMvc.perform(get("/api/v1/events").param("q", draftTitle))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void theCatalogIsPaginatedWithoutOverlapAndFiltersByVenue() throws Exception {
        String tag = uniqueTitle("paged");
        Instant sameDate = Instant.now().plus(40, ChronoUnit.DAYS);
        for (int i = 0; i < 3; i++) {
            String location = mockMvc.perform(authenticated(post("/api/v1/events")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body(tag + "-" + i, sameDate, 10))))
                    .andReturn().getResponse().getHeader("Location");
            mockMvc.perform(authenticated(post(URI.create(location + "/publish"))))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(get("/api/v1/events").param("q", tag).param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].title").value(tag + "-0"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
        mockMvc.perform(get("/api/v1/events").param("q", tag).param("size", "2").param("page", "1"))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].title").value(tag + "-2"));

        mockMvc.perform(get("/api/v1/events").param("q", tag).param("venue", " casablanca "))
                .andExpect(jsonPath("$.totalElements").value(3));
        mockMvc.perform(get("/api/v1/events").param("q", tag).param("venue", "Rabat"))
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/api/v1/events/venues"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@=='Casablanca')]").isNotEmpty());
    }

    @Test
    void rejectsPageParametersOutOfBounds() throws Exception {
        mockMvc.perform(get("/api/v1/events").param("size", "101")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/events").param("size", "0")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/events").param("page", "-1")).andExpect(status().isBadRequest());
    }

    @Test
    void publishesItsOpenApiContract() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.version").value("v1"))
                .andExpect(jsonPath("$.paths['/api/v1/events'].get.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/events'].post.responses['201'].content").exists())
                .andExpect(jsonPath("$.paths['/api/v1/events/{id}'].get").exists());
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }

    @Test
    void aDraftIsHiddenFromThePublicDetailButReadableForManagement() throws Exception {
        String id = createEvent(uniqueTitle("hidden"), 100);

        mockMvc.perform(get("/api/v1/events/{id}", id)).andExpect(status().isNotFound());
        mockMvc.perform(authenticated(get("/api/v1/events/admin/{id}", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"));

        mockMvc.perform(authenticated(post("/api/v1/events/{id}/publish", id)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/events/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"));
    }

    @Test
    void publishThenClose() throws Exception {
        String id = createEvent(uniqueTitle("flow"), 100);

        mockMvc.perform(authenticated(post("/api/v1/events/{id}/publish", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"));

        mockMvc.perform(authenticated(post("/api/v1/events/{id}/close", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
    }

    @Test
    void invalidTransitionsReturn409() throws Exception {
        String id = createEvent(uniqueTitle("transition"), 100);

        // a DRAFT cannot be closed
        mockMvc.perform(authenticated(post("/api/v1/events/{id}/close", id)))
                .andExpect(status().isConflict());

        mockMvc.perform(authenticated(post("/api/v1/events/{id}/publish", id)))
                .andExpect(status().isOk());
        // already published
        mockMvc.perform(authenticated(post("/api/v1/events/{id}/publish", id)))
                .andExpect(status().isConflict());
    }

    @Test
    void theCapacityOfAPublishedEventCanGrowButNotShrink() throws Exception {
        String title = uniqueTitle("capacity");
        String id = createEvent(title, 100);
        mockMvc.perform(authenticated(post("/api/v1/events/{id}/publish", id)))
                .andExpect(status().isOk());

        mockMvc.perform(authenticated(put("/api/v1/events/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(title, 50))))
                .andExpect(status().isConflict());

        mockMvc.perform(authenticated(put("/api/v1/events/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(title, 150))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.capacity").value(150));
    }

    @Test
    void anEventThatHasStartedLeavesTheCatalogButKeepsItsPage() throws Exception {
        String title = uniqueTitle("started");
        String venue = uniqueTitle("venue");
        String location = mockMvc.perform(authenticated(post("/api/v1/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(title, 100).replace("Casablanca", venue))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");
        String id = location.substring(location.lastIndexOf('/') + 1);
        mockMvc.perform(authenticated(post("/api/v1/events/{id}/publish", id)))
                .andExpect(status().isOk());

        moveToThePast(id);

        mockMvc.perform(get("/api/v1/events").param("q", title))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/api/v1/events/venues"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@ == '%s')]".formatted(venue)).doesNotExist());
        mockMvc.perform(get("/api/v1/events/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"));
    }

    @Test
    void aDraftWhoseStartHasPassedCannotBePublished() throws Exception {
        String id = createEvent(uniqueTitle("late"), 100);
        moveToThePast(id);

        mockMvc.perform(authenticated(post("/api/v1/events/{id}/publish", id)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("An event that has already started cannot be published"));
    }

    @Test
    void unknownEventReturns404() throws Exception {
        mockMvc.perform(get("/api/v1/events/{id}", 999999)).andExpect(status().isNotFound());
    }
}
