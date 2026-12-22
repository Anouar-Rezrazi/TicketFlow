package com.ticketflow.bookingservice.service;

import com.ticketflow.bookingservice.client.CustomerClient;
import com.ticketflow.bookingservice.dto.CustomerResponse;
import com.ticketflow.bookingservice.exceptions.CustomerServiceUnavailableException;
import com.ticketflow.bookingservice.exceptions.NoCustomerProfileException;
import com.ticketflow.bookingservice.exceptions.NotYourCustomerException;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Finds the customer profile of the signed-in account (step-10). The browser no longer decides
 * which customer a booking is for: it is always the caller's own profile.
 */
@Component
public class CurrentCustomer {

    private final CustomerClient customers;

    public CurrentCustomer(CustomerClient customers) {
        this.customers = customers;
    }

    /**
     * @param bearerToken  the caller's access token, forwarded to customer-service
     * @param requestedId  the customerId the client sent, or null
     * @return the id of the caller's profile
     */
    public Long resolve(String bearerToken, Long requestedId) {
        Optional<CustomerResponse> me = customers.me("Bearer " + bearerToken);
        if (me == null) {
            throw new CustomerServiceUnavailableException();
        }
        Long id = me.map(CustomerResponse::id).orElseThrow(NoCustomerProfileException::new);
        if (requestedId != null && !requestedId.equals(id)) {
            throw new NotYourCustomerException(requestedId);
        }
        return id;
    }
}
