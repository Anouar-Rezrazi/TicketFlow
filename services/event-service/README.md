# event-service

> Events catalog: the second business microservice of TicketFlow.

## Concept illustrated
A second REST service, built exactly like `customer-service`, that **registers itself
in Eureka** from day one. The gateway finds it by name (`lb://event-service`) and exposes it through an
explicit route on `/api/v1/events/**`.

It also shows a small **life cycle** (state machine) enforced by the domain object:
`DRAFT -> PUBLISHED -> CLOSED`.

## Overview
- **Port:** 8082
- **Database:** PostgreSQL (`ticketflow_events`), schema managed by Flyway (`db/migration/V1__init.sql`)
- **Depends on:** `event-db` (PostgreSQL), `discovery-server` (8761) for registration, `config-server` (8888, optional)

| Method | Path | Description |
|---|---|---|
| POST | `/api/v1/events` | Create an event (201 + Location), always as a `DRAFT` |
| GET | `/api/v1/events` | Public catalog: **PUBLISHED** events that have not started yet, ordered by date. Optional `?q=` (text) and `?venue=` filters. Paginated: `?page=0&size=20` (size max 100) |
| GET | `/api/v1/events/venues` | Venues of the events the catalog lists |
| GET | `/api/v1/events/{id}` | Public detail (also of a started or closed event). A `DRAFT` answers 404, as if it did not exist |
| GET | `/api/v1/events/admin/{id}` | Get one event whatever its status (back-office) |
| PUT | `/api/v1/events/{id}` | Update an event |
| POST | `/api/v1/events/{id}/publish` | `DRAFT -> PUBLISHED` |
| POST | `/api/v1/events/{id}/close` | `PUBLISHED -> CLOSED` |

Fields: `title`, `description`, `venue`, `startsAt` (ISO-8601, must be in the future),
`price` (>= 0), `capacity` (>= 1), `status`.

Business rules:
- A `CLOSED` event cannot be modified.
- Once `PUBLISHED`, the capacity can grow but never be lowered: seats may already be sold, and the
  booking service (a later step) owns that count.
- An invalid transition (publish twice, close a draft...) answers **409**.
- A draft whose start time has passed cannot be published (**409**).
- Nothing closes an event when it starts: it simply leaves the catalog, and `booking-service` refuses
  bookings for it. Its page stays readable by its id.

Errors follow RFC 9457 (`ProblemDetail`): 400 validation, 404 not found, 409 invalid state.

## Security
The service is a JWT resource server (Keycloak realm `ticketflow`, audience `ticketflow-api`), so it checks
tokens itself even behind the gateway:
- public: `GET /api/v1/events`, `/api/v1/events/venues`, `/api/v1/events/{id}`, health, OpenAPI docs;
- `ORGANIZER` or `ADMIN`: create, update, publish, close, and `GET /api/v1/events/admin/{id}`.

## API contract (OpenAPI)
With the service running: interactive documentation at http://localhost:8082/swagger-ui.html, raw contract at
http://localhost:8082/v3/api-docs. It is generated from the code and not exposed by the gateway.

Lists answer `{"content": [...], "page": 0, "size": 20, "totalElements": 42, "totalPages": 3}`; an
out-of-range `page` or `size` answers 400.

## Package layout
    controllers/   REST endpoints
    service/       business logic
    repos/         Spring Data repositories
    entities/      JPA entity + life cycle rules (Event, EventStatus)
    dto/           request/response records (the API contract)
    exceptions/    domain exceptions and their HTTP mapping

## Service discovery
The service registers itself in Eureka under the name `event-service`
(`spring.application.name`). Eureka address: `eureka.client.service-url.defaultZone`,
overridable with the `EUREKA_URL` environment variable (default `http://localhost:8761/eureka/`).

## Central configuration
The service imports shared configuration from the Config Server
(`spring.config.import=optional:configserver:...`, default `http://localhost:8888`, `CONFIG_SERVER_URL` in Compose).
It gets `config-repo/application.yml`; add `config-repo/event-service.yml` for settings specific to it.
The service still starts without the Config Server (`optional:`).

## Run locally
Optional: start the registry first (`./mvnw -pl services/discovery-server spring-boot:run`).

    ./mvnw -pl services/event-service spring-boot:run

Create, publish and list an event (replace the date by a future one). Writing needs an `ORGANIZER` or
`ADMIN` access token: sign in at http://localhost:4200 as `organizer` and copy `accessToken` from the
browser's session storage (`ticketflow.auth.tokens`).

    TOKEN=<access-token>
    curl -i -X POST localhost:8082/api/v1/events \
      -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
      -d '{"title":"Gnawa Festival","venue":"Essaouira","startsAt":"2030-06-20T20:00:00Z","price":250.00,"capacity":500}'

    curl -i -X POST localhost:8082/api/v1/events/1/publish -H "Authorization: Bearer $TOKEN"
    curl localhost:8082/api/v1/events

## Through the gateway
With discovery-server, event-service and api-gateway running, wait about 30 s and call:

    curl localhost:8080/api/v1/events

The explicit `/api/v1/events/**` route targets `lb://event-service`, resolved through Eureka.

## Run with Docker
Copy `infra/.env.example` to `infra/.env` and fill in its values, then run:

    docker compose --env-file infra/.env -f infra/docker-compose.yml up --build event-service

## Run the tests
    ./mvnw -pl services/event-service test

Tests run with `eureka.client.enabled=false` and Testcontainers PostgreSQL (requires Docker), so no registry or manual database setup is needed.

## Exercise
1. Start the three services and open http://localhost:8761. Which names appear? Call
   `event-service` through the gateway. Which gateway route makes that possible?
2. Try to lower the capacity of a published event, then to modify a closed one. Which
   status do you get, and why 409 rather than 400?
3. Add a `GET /api/v1/events?from=...&to=...` filter on the date, with a test.

## Common pitfalls
- A new event is a `DRAFT` and does **not** appear in the catalog until it is published.
- `startsAt` must be a future ISO-8601 instant (`2030-06-20T20:00:00Z`); a past date answers 400.
- Business rules live in the `Event` entity (`publish()`, `close()`, `update(...)`), not in the
  controller: they are unit-tested without Spring or a database.
- An in-memory database is fine for learning but never shared between services:
  each service owns its data.
