package com.ticketflow.customerservice.controllers;

import com.ticketflow.customerservice.dto.CustomerRequest;
import com.ticketflow.customerservice.dto.CustomerResponse;
import com.ticketflow.customerservice.dto.PageResponse;
import com.ticketflow.customerservice.service.Caller;
import com.ticketflow.customerservice.service.CustomerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@Tag(name = "Customers")
@RequestMapping("/api/v1/customers")
public class CustomerController {

    private final CustomerService service;

    public CustomerController(CustomerService service) {
        this.service = service;
    }

    @Operation(summary = "Create the profile of the signed-in account",
            description = "The profile is linked to the account of the access token. An account has one profile. "
                    + "A profile created before accounts existed, with the account's verified email, is linked "
                    + "instead (200).")
    @ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "200", description = "An existing profile with this verified email was linked")
    @ApiResponse(responseCode = "409", description = "The account already has a profile, or the email is taken")
    @PostMapping
    ResponseEntity<CustomerResponse> create(@Valid @RequestBody CustomerRequest request, JwtAuthenticationToken auth) {
        CustomerService.Registration registration = service.createFor(Caller.from(auth), request);
        CustomerResponse body = CustomerResponse.from(registration.customer());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(body.id()).toUri();
        return registration.created()
                ? ResponseEntity.created(location).body(body)
                : ResponseEntity.ok().location(location).body(body);
    }

    @Operation(summary = "The profile of the signed-in account",
            description = "404 when the account has no profile yet.")
    @GetMapping("/me")
    CustomerResponse me(JwtAuthenticationToken auth) {
        return CustomerResponse.from(service.me(Caller.from(auth)));
    }

    @Operation(summary = "Update the profile of the signed-in account")
    @PutMapping("/me")
    CustomerResponse updateMe(@Valid @RequestBody CustomerRequest request, JwtAuthenticationToken auth) {
        return CustomerResponse.from(service.updateMe(Caller.from(auth), request));
    }

    @Operation(summary = "Get one customer",
            description = "Only its owner or an administrator; anyone else gets 404.")
    @GetMapping("/{id}")
    CustomerResponse get(@PathVariable Long id, JwtAuthenticationToken auth) {
        return CustomerResponse.from(service.getFor(id, Caller.from(auth)));
    }

    @Operation(summary = "List the customers, oldest first")
    @GetMapping
    PageResponse<CustomerResponse> list(@RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
                                        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return PageResponse.from(service.list(page, size), CustomerResponse::from);
    }

    @Operation(summary = "Update a customer",
            description = "Only its owner or an administrator; anyone else gets 404.")
    @PutMapping("/{id}")
    CustomerResponse update(@PathVariable Long id, @Valid @RequestBody CustomerRequest request,
                            JwtAuthenticationToken auth) {
        return CustomerResponse.from(service.updateFor(id, request, Caller.from(auth)));
    }

    @Operation(summary = "Delete a customer")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
