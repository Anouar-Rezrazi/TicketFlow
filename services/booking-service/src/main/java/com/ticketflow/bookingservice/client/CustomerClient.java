package com.ticketflow.bookingservice.client;

import com.ticketflow.bookingservice.dto.CustomerResponse;
import java.util.Optional;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;

/**
 * Asks customer-service which customer profile belongs to the signed-in account (step-10).
 * <p>
 * The caller's own access token is forwarded, so customer-service answers for that account and
 * nobody else. It is passed as an explicit header parameter, not read from the security context:
 * with the circuit breaker on, the call runs on another thread where that context is empty.
 * <p>
 * {@code dismiss404}: "this account has no profile yet" is {@code Optional.empty()}, a normal
 * answer that does not count as a failure. The fallback returns {@code null} when customer-service
 * cannot be reached, so booking-service answers 503 instead of 409.
 */
@FeignClient(name = "customer-service", contextId = "customerClient",
        fallback = CustomerClientFallback.class, dismiss404 = true)
public interface CustomerClient {

    @GetMapping("/api/v1/customers/me")
    Optional<CustomerResponse> me(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization);
}
