# booking-service

> Bookings: seats held, confirmed or cancelled, never oversold.

## Concepts illustrated
- **Synchronous call with OpenFeign**: before booking, the service asks `event-service` (found through
  Eureka as `lb://event-service`) whether the event can be booked.
- **Resilience4J**: circuit breaker, retry and time limiter around that call. When `event-service` is
  down, a fallback makes booking answer **503** instead of hanging, and listings still work without
  event titles (degraded mode).
- **Atomic inventory**: seats are taken with one conditional `UPDATE`, so two customers can never get the
  same last seat.
- **Temporary holds**: a new booking holds its seats for a limited time, then expires.
- **Idempotency**: retrying the same request does not create a second booking.

## Overview
- **Port:** 8083
- **Database:** PostgreSQL (`ticketflow_bookings`), schema managed by Flyway (`V1__init.sql`,
  `V2__inventory_holds_idempotency.sql`)
- **Depends on:** `booking-db` (PostgreSQL), `event-service` and `customer-service` (through Eureka), `discovery-server` (8761),
  Keycloak (token keys), `config-server` (8888, optional)

| Method | Path | Description |
|---|---|---|
| POST | `/api/v1/bookings` | Hold seats for the signed-in account's profile: `{"eventId":1,"seats":2}`. Optional `Idempotency-Key` header. 201 + `PENDING` booking with its `expiresAt` |
| GET | `/api/v1/bookings/me` | The signed-in account's bookings, newest first. Paginated: `?page=0&size=20` (size max 100) |
| GET | `/api/v1/bookings/{id}` | One booking, with its event title: its owner or an administrator, otherwise 404 |
| GET | `/api/v1/bookings?customerId=` or `?eventId=` | Bookings of a customer or of an event, newest first (administrators). Paginated |
| POST | `/api/v1/bookings/{id}/confirm` | `PENDING -> CONFIRMED` (stands in for payment until `payment-service` exists) |
| POST | `/api/v1/bookings/{id}/cancel` | `PENDING` or `CONFIRMED` `-> CANCELLED`; the seats go back on sale |
| GET | `/api/v1/bookings/booked-seats?eventId=` | Seats held by the active (`PENDING` and `CONFIRMED`) bookings of an event |

## Booking life cycle

    PENDING ──confirm──► CONFIRMED
       │                    │
       ├──cancel──► CANCELLED ◄──cancel──┘
       └──hold runs out──► EXPIRED

- A booking is accepted only if the event is **PUBLISHED** and **has not started yet**. A draft or unknown
  event, a closed event and a started event all answer **409**.
- Not enough seats left answers **409**. The `event_inventory` table counts the seats of each event, and
  database `CHECK` constraints forbid a negative stock or more seats than the capacity, even if the code
  had a bug.
- A hold lasts `booking.hold.ttl` (default 10 minutes, `BOOKING_HOLD_TTL`). A scheduled job
  (`BookingExpiryJob`, every `booking.hold.sweep-interval`, default 30 s) marks expired holds `EXPIRED`
  and releases their seats. Confirming an expired hold answers **410 Gone**.
- Sending the same request again with the same `Idempotency-Key` returns the booking created the first
  time. Reusing a key for a different request answers **422**.
- When V2 is applied to an existing database, each event's inventory starts from the seats already
  booked, so existing bookings still count.

Errors follow RFC 9457 (`ProblemDetail`).

## Calling event-service
`EventClient` reads the **public** event endpoint (`GET /api/v1/events/{id}`) without a token: booking
only ever books published events, so it needs no privileged access. With `dismiss404 = true`, a 404 (a
draft or an unknown event) becomes `Optional.empty()` and does not count as a failure for the circuit
breaker. The fallback returns `null`, which keeps "event-service is down" (503) distinct from "this event
does not exist" (409).

## Security
JWT resource server (Keycloak realm `ticketflow`, audience `ticketflow-api`):
- public: `GET /api/v1/bookings/booked-seats`, health, OpenAPI docs;
- `CUSTOMER` or `ADMIN`: create bookings, `GET /me`, read, confirm and cancel a booking;
- `ADMIN`: list bookings by customer or by event.

### Ownership (step-10)
- Each booking stores the account that made it (`owner_id`, the token's `sub`; migration `V3`).
- **Creating:** `CurrentCustomer` asks customer-service for the caller's profile
  (`GET /api/v1/customers/me`, through `CustomerClient`) and books for that profile. A `customerId` in the
  body is optional; if it names another profile the answer is 403. No profile yet: 409 "No customer
  profile". customer-service unreachable: 503.
- `CustomerClient` forwards the caller's own token as an explicit header parameter. Reading it from the
  security context would not work: with the circuit breaker on, the call runs on another thread.
- **Reading, confirming, cancelling:** only the owner or an administrator; anyone else gets 404, so the
  booking's existence is not revealed. The idempotency replay is per customer, as before.
- Bookings made before step-10 have no owner: only administrators can see them.

## API contract (OpenAPI)
With the service running: http://localhost:8083/swagger-ui.html, raw contract at
http://localhost:8083/v3/api-docs. It is not exposed by the gateway.

## Run with Docker
Copy `infra/.env.example` to `infra/.env` and fill in its values, then run:

    docker compose --env-file infra/.env -f infra/docker-compose.yml up -d --build booking-service

Booking needs `event-service`, `discovery-server` and Keycloak; starting the whole platform is simpler
(see the root `README.md`).

## Run the tests
    ./mvnw -pl services/booking-service test

Tests use Testcontainers PostgreSQL (requires Docker), a local JWKS server for tokens (`JwtTestSupport`) and
a stub event-service. `BookingInventoryTest` races several bookings for the last seat.

## Exercises
1. Book the last seats of an event from two terminals at the same time. How many bookings succeed? Where
   is the guarantee: in Java or in PostgreSQL?
2. Set `BOOKING_HOLD_TTL=PT1M`, book, and wait. What happens to `booked-seats`?
3. Send the same `POST` twice with the same `Idempotency-Key`, then with a different body. Compare the
   answers.

## Common pitfalls
- Checking stock with a `SELECT` and then saving is a race: two requests can both see the last seat.
  The check and the update must be one statement (or the row must be locked).
- Never retry a non-idempotent `POST` blindly after a timeout: without an idempotency key, it may book
  twice.
