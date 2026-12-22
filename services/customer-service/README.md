# customer-service

> Customer profiles: the first business microservice of TicketFlow.

## Concept illustrated
A standalone Spring Boot REST service with its own database. It owns customer
data (name, email, phone). Authentication is delegated to Keycloak (`step-08-security`);
this service only manages the business profile.

## Overview
- **Port:** 8081
- **Database:** PostgreSQL (`ticketflow_customers`), schema managed by Flyway (`db/migration/`; `V2` links profiles to Keycloak accounts)
- **Depends on:** `customer-db` (PostgreSQL), `discovery-server` (8761) for registration, `config-server` (8888, optional)

| Method | Path | Description |
|---|---|---|
| POST | `/api/v1/customers` | Create the signed-in account's profile (201 + Location). 409 if the account already has one or the email is taken |
| GET | `/api/v1/customers/me` | The signed-in account's profile; 404 if it has none yet |
| PUT | `/api/v1/customers/me` | Update the signed-in account's profile |
| GET | `/api/v1/customers/{id}` | Get one customer: its owner or an administrator, otherwise 404 |
| GET | `/api/v1/customers` | List customers (administrators). Paginated: `?page=0&size=20` (size max 100) |
| PUT | `/api/v1/customers/{id}` | Update a customer: its owner or an administrator, otherwise 404 |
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
- public: health, OpenAPI docs;
- `CUSTOMER` or `ADMIN`: create a profile, `GET`/`PUT /api/v1/customers/me`, `GET`/`PUT /api/v1/customers/{id}`;
- `ADMIN`: list and delete customers;
- any valid token: the diagnostic endpoints `whoami` and `config-demo`.

### Ownership (step-10)
A profile belongs to one Keycloak account: the `keycloak_id` column stores the `sub` claim of the token
that created it (unique). `CustomerService` then applies one rule: a customer reads and changes only
their own profile, an administrator any profile. Someone else's profile answers 404, so its existence is
not revealed. The caller is read from the verified token (`Caller`), never from the request body.

Profiles created before step-10 have no account. When a user creates a profile with the same email, the
old profile is linked to their account instead of being duplicated, but only if Keycloak says that email
is verified (`email_verified` claim). Otherwise anyone could take over a profile by typing its email.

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

    # TOKEN: an access token of a CUSTOMER account (see the root README, "Security")
    curl -i -X POST localhost:8081/api/v1/customers \
      -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
      -d '{"firstName":"Sara","lastName":"Idrissi","email":"sara@example.com"}'
    curl -i localhost:8081/api/v1/customers/me -H "Authorization: Bearer $TOKEN"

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
