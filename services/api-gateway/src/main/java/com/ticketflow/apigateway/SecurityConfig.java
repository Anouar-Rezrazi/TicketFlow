package com.ticketflow.apigateway;

import com.ticketflow.security.KeycloakRealmRoleConverter;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtGrantedAuthoritiesConverterAdapter;
import org.springframework.security.web.server.SecurityWebFilterChain;

@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Bean
    SecurityWebFilterChain securityWebFilterChain(
            ServerHttpSecurity http,
            ReactiveJwtDecoder jwtDecoder) {
        http.csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(exchanges -> exchanges
                        .pathMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
                        .pathMatchers(HttpMethod.GET,
                                "/api/v1/events",
                                "/api/v1/events/",
                                "/api/v1/events/venues",
                                "/api/v1/events/{id}")
                        .permitAll()
                        .pathMatchers(HttpMethod.GET, "/api/v1/bookings/booked-seats")
                        .permitAll()
                        .pathMatchers(HttpMethod.GET,
                                "/api/v1/customers/whoami",
                                "/api/v1/customers/config-demo")
                        .authenticated()
                        // step-10: a profile belongs to an account, so creating one requires signing in.
                        .pathMatchers(HttpMethod.POST, "/api/v1/customers", "/api/v1/customers/")
                        .hasAnyRole("CUSTOMER", "ADMIN")
                        .pathMatchers("/api/v1/customers/me")
                        .hasAnyRole("CUSTOMER", "ADMIN")
                        .pathMatchers(HttpMethod.GET, "/api/v1/customers")
                        .hasRole("ADMIN")
                        .pathMatchers(HttpMethod.DELETE, "/api/v1/customers/{id}")
                        .hasRole("ADMIN")
                        .pathMatchers(HttpMethod.GET, "/api/v1/customers/{id}")
                        .hasAnyRole("CUSTOMER", "ADMIN")
                        .pathMatchers(HttpMethod.PUT, "/api/v1/customers/{id}")
                        .hasAnyRole("CUSTOMER", "ADMIN")
                        .pathMatchers(HttpMethod.GET, "/api/v1/events/admin/{id}")
                        .hasAnyRole("ORGANIZER", "ADMIN")
                        .pathMatchers(HttpMethod.POST, "/api/v1/events")
                        .hasAnyRole("ORGANIZER", "ADMIN")
                        .pathMatchers(HttpMethod.PUT, "/api/v1/events/{id}")
                        .hasAnyRole("ORGANIZER", "ADMIN")
                        .pathMatchers(HttpMethod.POST, "/api/v1/events/{id}/publish")
                        .hasAnyRole("ORGANIZER", "ADMIN")
                        .pathMatchers(HttpMethod.POST, "/api/v1/events/{id}/close")
                        .hasAnyRole("ORGANIZER", "ADMIN")
                        // Listing any customer's or event's bookings is for administrators (step-10);
                        // a customer lists their own with GET /api/v1/bookings/me.
                        .pathMatchers(HttpMethod.GET, "/api/v1/bookings", "/api/v1/bookings/")
                        .hasRole("ADMIN")
                        .pathMatchers("/api/v1/bookings/**")
                        .hasAnyRole("CUSTOMER", "ADMIN")
                        .anyExchange().denyAll())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt
                                .jwtDecoder(jwtDecoder)
                                .jwtAuthenticationConverter(jwtAuthenticationConverter())));
        return http.build();
    }

    @Bean
    ReactiveJwtAuthenticationConverter jwtAuthenticationConverter() {
        ReactiveJwtAuthenticationConverter converter = new ReactiveJwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(
                new ReactiveJwtGrantedAuthoritiesConverterAdapter(
                        new KeycloakRealmRoleConverter()));
        return converter;
    }

    @Bean
    ReactiveJwtDecoder jwtDecoder(
            @Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}") String jwkSetUri,
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuerUri,
            @Value("${ticketflow.security.jwt.audience}") String audience) {
        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder
                .withJwkSetUri(jwkSetUri)
                .build();

        OAuth2TokenValidator<Jwt> issuerValidator =
                JwtValidators.createDefaultWithIssuer(issuerUri);
        OAuth2TokenValidator<Jwt> audienceValidator =
                new JwtClaimValidator<List<String>>(
                        "aud",
                        claims -> claims != null && claims.contains(audience));

        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                issuerValidator,
                audienceValidator));
        return decoder;
    }
}
