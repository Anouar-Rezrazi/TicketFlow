# customer-service

> Customer profiles: the first business microservice of TicketFlow.

## Concept illustrated
A standalone Spring Boot REST service with its own database. It owns customer
data (name, email, phone). Authentication is delegated to Keycloak (`step-08-security`);
this service only manages the business profile.

## Overview
- **Port:** 8081
- **Database:** PostgreSQL (`ticketflow_customers`), schema managed by Flyway (`db/migration/V1__init.sql`)
- **Depends on:** `customer-db` (PostgreSQL), `discovery-server` (8761) for registration, `config-server` (8888, optional)

| Method | Path | Description |
|---|---|---|
| POST | `/api/v1/customers` | Create a customer (201 + Location) |
| GET | `/api/v1/customers/{id}` | Get one customer |
| GET | `/api/v1/customers` | List customers. Paginated: `?page=0&size=20` (size max 100) |
| PUT | `/api/v1/customers/{id}` | Update a customer |
| DELETE | `/api/v1/customers/{id}` | Delete a customer |
| GET | `/api/v1/customers/whoami` | Which instance answered (service name + port), for the load-balancing demo |

## Service discovery
Since `step-03-discovery` the service registers itself in Eureka under the name
`customer-service` (the value of `spring.application.name`). This is the name the
gateway uses in `lb://customer-service`, so nobody needs to know its host or port.

- Eureka address: `eureka.client.service-url.defaultZone`, overridable with the
  `EUREKA_URL` environment variable (default `http://localhost:8761/eureka/`).
- `eureka.instance.prefer-ip-address=true` registers the IP instead of the machine
  name, which avoids name-resolution problems in containers.
- If Eureka is not running, the service still starts and answers on 8081; it only
  logs registration errors.

Errors follow RFC 9457 (`ProblemDetail`): 400 validation, 404 not found, 409 duplicate email.

## Security
The service is a JWT resource server (Keycloak realm `ticketflow`, audience `ticketflow-api`):
- public: `POST /api/v1/customers` (create a profile), health, OpenAPI docs;
- `CUSTOMER` or `ADMIN`: `GET` and `PUT /api/v1/customers/{id}`;
- `ADMIN`: list and delete customers;
- any valid token: the diagnostic endpoints `whoami` and `config-demo`.

The profile is not bound to the Keycloak account yet, so a customer could read another profile by its id.
Binding it (and checking ownership) is `step-10-customer-profile`.

## API contract (OpenAPI)
With the service running: interactive documentation at http://localhost:8081/swagger-ui.html, raw contract at
http://localhost:8081/v3/api-docs. It is generated from the code and not exposed by the gateway.

Lists answer `{"content": [...], "page": 0, "size": 20, "totalElements": 42, "totalPages": 3}`; an
out-of-range `page` or `size` answers 400.

## Package layout
    controllers/   REST endpoints
    service/       business logic
    repos/         Spring Data repositories
    entities/      JPA entities
    dto/           request/response records (the API contract)
    exceptions/    domain exceptions and their HTTP mapping

## Central configuration
At startup the service imports its configuration from the Config Server
(`spring.config.import=optional:configserver:...`, default `http://localhost:8888`, `CONFIG_SERVER_URL` in Compose).
Values from `config-repo/customer-service.yml` and `config-repo/application.yml` override the local file.
`GET /api/v1/customers/config-demo` shows a served value; change it and `POST /actuator/refresh` to reload it live.
The service still starts without the Config Server (`optional:`).

## Run locally
Optional: start the registry first (`./mvnw -pl services/discovery-server spring-boot:run`)
and look for `CUSTOMER-SERVICE` on http://localhost:8761 (up to ~30 s).

    ./mvnw -pl services/customer-service spring-boot:run

    curl -i -X POST localhost:8081/api/v1/customers \
      -H 'Content-Type: application/json' \
      -d '{"firstName":"Sara","lastName":"Idrissi","email":"sara@example.com"}'

## Run with Docker
Copy `infra/.env.example` to `infra/.env` and fill in its values, then run:

    docker compose --env-file infra/.env -f infra/docker-compose.yml up --build customer-service

## Run the tests
    ./mvnw -pl services/customer-service test

Tests run with `eureka.client.enabled=false` and Testcontainers PostgreSQL (requires Docker), so no registry or manual database setup is needed.

## Exercise
1. Add a `GET /api/v1/customers?email=...` search endpoint with a test.
2. Restart the service and list customers. Why is the list empty? What would
   you change to keep the data?

## Common pitfalls
- Exposing JPA entities directly in the API couples your contract to your
  database schema: that is why we use `CustomerResponse`.
- `open-in-view` is disabled on purpose to avoid lazy-loading surprises.
- An in-memory database is fine for learning but never shared between
  services: each service owns its data.
