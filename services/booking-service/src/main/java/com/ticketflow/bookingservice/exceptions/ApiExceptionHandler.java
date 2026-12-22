package com.ticketflow.bookingservice.exceptions;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Maps domain exceptions to RFC 9457 problem responses.
 * The parent class already handles validation errors (400).
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(BookingNotFoundException.class)
    ProblemDetail handleNotFound(BookingNotFoundException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(EventNotAvailableException.class)
    ProblemDetail handleEventNotAvailable(EventNotAvailableException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
    }

    /** Sold out: the atomic reservation could not take the requested seats. */
    @ExceptionHandler(NotEnoughSeatsException.class)
    ProblemDetail handleNotEnoughSeats(NotEnoughSeatsException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        problem.setTitle("Not enough seats");
        return problem;
    }

    @ExceptionHandler(InvalidBookingStateException.class)
    ProblemDetail handleInvalidState(InvalidBookingStateException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
    }

    /** The hold ran out: 410 Gone, the client must create a new booking. */
    @ExceptionHandler(BookingExpiredException.class)
    ProblemDetail handleExpired(BookingExpiredException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.GONE, ex.getMessage());
        problem.setTitle("Booking expired");
        return problem;
    }

    /** Same Idempotency-Key, different body: 422, as in the IETF Idempotency-Key draft. */
    @ExceptionHandler(IdempotencyKeyReusedException.class)
    ProblemDetail handleKeyReused(IdempotencyKeyReusedException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, ex.getMessage());
    }

    /**
     * A database constraint refused the write (duplicate Idempotency-Key from a concurrent request,
     * or an inventory CHECK). Nothing was written; the client can safely retry.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail handleIntegrityViolation(DataIntegrityViolationException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "The request conflicts with another one that was processed at the same time; please retry");
    }

    /** TP5: event-service is down or circuit breaker is open → 503. */
    @ExceptionHandler(NoCustomerProfileException.class)
    ProblemDetail handleNoProfile(NoCustomerProfileException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        problem.setTitle("No customer profile");
        return problem;
    }

    @ExceptionHandler(NotYourCustomerException.class)
    ProblemDetail handleNotYourCustomer(NotYourCustomerException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    @ExceptionHandler(CustomerServiceUnavailableException.class)
    ProblemDetail handleCustomerServiceUnavailable(CustomerServiceUnavailableException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
    }

    @ExceptionHandler(EventServiceUnavailableException.class)
    ProblemDetail handleEventServiceUnavailable(EventServiceUnavailableException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
    }
}
