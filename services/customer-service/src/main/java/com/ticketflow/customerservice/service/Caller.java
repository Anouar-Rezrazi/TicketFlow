package com.ticketflow.customerservice.service;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Who is calling, read from the verified access token: the Keycloak user id ({@code sub}), the
 * account email and whether Keycloak verified it, and whether the caller is an administrator.
 * The browser never chooses these values.
 */
public record Caller(String subject, String email, boolean emailVerified, boolean admin) {

    public static Caller from(JwtAuthenticationToken authentication) {
        Jwt jwt = authentication.getToken();
        boolean admin = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        return new Caller(jwt.getSubject(), jwt.getClaimAsString("email"),
                Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified")), admin);
    }
}
