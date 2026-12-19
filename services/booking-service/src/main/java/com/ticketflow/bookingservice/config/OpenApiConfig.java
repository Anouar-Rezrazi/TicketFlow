package com.ticketflow.bookingservice.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.context.annotation.Configuration;

/** Title and version of the contract served at /v3/api-docs and shown in /swagger-ui.html. */
@Configuration
@OpenAPIDefinition(info = @Info(title = "TicketFlow booking-service", version = "v1",
        description = "Booking creation and lookup. Errors follow RFC 9457 (ProblemDetail)."))
public class OpenApiConfig {
}
