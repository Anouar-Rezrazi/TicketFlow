package com.ticketflow.bookingservice.client;

import com.ticketflow.bookingservice.dto.CustomerResponse;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** customer-service is unreachable or its circuit breaker is open: {@code null} means "could not ask". */
@Component
public class CustomerClientFallback implements CustomerClient {

    @Override
    @SuppressWarnings("OptionalAssignedToNull")
    public Optional<CustomerResponse> me(String authorization) {
        return null;
    }
}
