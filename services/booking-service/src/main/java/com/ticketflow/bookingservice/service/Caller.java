package com.ticketflow.bookingservice.service;

import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Who is calling, from the verified access token: the Keycloak user id ({@code sub}) and the ADMIN role. */
public record Caller(String subject, boolean admin) {

    public static Caller from(JwtAuthenticationToken authentication) {
        boolean admin = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        return new Caller(authentication.getToken().getSubject(), admin);
    }
}
