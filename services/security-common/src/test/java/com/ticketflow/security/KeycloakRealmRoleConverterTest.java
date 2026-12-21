package com.ticketflow.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class KeycloakRealmRoleConverterTest {

    private final KeycloakRealmRoleConverter converter = new KeycloakRealmRoleConverter();

    @Test
    void convertsRealmRoles() {
        Jwt jwt = jwt(Map.of("realm_access", Map.of("roles", List.of("CUSTOMER", "ADMIN"))));

        assertThat(converter.convert(jwt))
                .extracting("authority")
                .containsExactly("ROLE_CUSTOMER", "ROLE_ADMIN");
    }

    @Test
    void returnsNoAuthoritiesWhenRealmAccessIsMissing() {
        assertThat(converter.convert(jwt(Map.of()))).isEmpty();
    }

    @Test
    void returnsNoAuthoritiesWhenRealmAccessIsMalformed() {
        Jwt jwt = jwt(Map.of("realm_access", "not-a-map"));

        assertThat(converter.convert(jwt)).isEmpty();
    }

    @Test
    void returnsNoAuthoritiesWhenRolesIsMalformed() {
        Jwt jwt = jwt(Map.of("realm_access", Map.of("roles", "not-a-list")));

        assertThat(converter.convert(jwt)).isEmpty();
    }

    @Test
    void filtersNonStringRoles() {
        Jwt jwt = jwt(Map.of("realm_access", Map.of("roles", List.of("CUSTOMER", 42))));

        assertThat(converter.convert(jwt))
                .extracting("authority")
                .containsExactly("ROLE_CUSTOMER");
    }

    private static Jwt jwt(Map<String, Object> claims) {
        return Jwt.withTokenValue("test")
                .header("alg", "none")
                .claims(existing -> existing.putAll(claims))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
    }
}
