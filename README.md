# TicketFlow

**A hands-on reference project for learning Spring Cloud and microservices, built around a real-world ticket booking platform.**

TicketFlow is an open-source educational project that takes you from
"what is a microservice?" to building resilient, event-driven, observable
distributed systems with the Spring ecosystem.

Instead of yet another e-commerce demo, it tackles problems that naturally
require distributed-systems patterns: limited seat inventory, concurrent
bookings, unreliable payment providers, and asynchronous notifications.

Le cahier des charges détaillé (en français) est disponible dans
[`docs/CAHIER_DES_CHARGES.md`](docs/CAHIER_DES_CHARGES.md). Il distingue les
composants déjà présents des éléments planifiés et des choix restant à valider.

## What you will learn

- **Service discovery & routing**: Eureka and Spring Cloud Gateway
- **Centralized configuration**: Spring Cloud Config with dynamic refresh
- **Inter-service communication**: declarative REST clients with OpenFeign
- **Resilience**: circuit breaker, retry, timeout, bulkhead and fallbacks (Resilience4J)
- **Security**: Keycloak (OpenID Connect), JWT checked by the gateway and by every service, role-based access
- **Consistency under concurrency**: atomic seat inventory, expiring holds, idempotent requests
- **Event-driven architecture**: asynchronous messaging with Apache Kafka
- **Distributed transactions**: Saga pattern, Outbox pattern, idempotency
- **Containerization**: Docker and Docker Compose
- **AI integration** *(later)*: natural-language search and RAG assistant with Spring AI

## Architecture

All six currently implemented microservices are wired into the parent Maven build (`pom.xml`), Docker Compose (`infra/docker-compose.yml`), and GitHub Actions CI (`.github/workflows/ci.yml`), with dedicated PostgreSQL databases and Flyway migrations for the three persistence services. Keycloak, with its own database, handles sign-in.

| Module | Role | Key technology | Status |
|---|---|---|---|
| `customer-service` | Customer profiles (CRUD) | Spring Web, JPA, PostgreSQL, Flyway | Done |
| `api-gateway` | Single entry point, Eureka & explicit routing | Spring Cloud Gateway | Done |
| `discovery-server` | Service registry | Eureka | Done |
| `event-service` | Events catalog (create, publish, close); events leave the catalog once they start | Spring Web, JPA, PostgreSQL, Flyway | Done |
| `config-server` | Centralized configuration | Spring Cloud Config | Done |
| `booking-service` | Bookings: atomic seat inventory, 10-minute holds, confirm/cancel, idempotent creation | Spring Web, JPA, PostgreSQL, Flyway, OpenFeign, Resilience4J | Done (payment pending) |
| `security-common` | Shared library: maps Keycloak realm roles to Spring Security authorities | Spring Security | Done |
| Keycloak | Identity provider: accounts, sign-in, sign-up, roles, JWT | Keycloak 26 (realm `ticketflow`) | Done |
| `payment-service` | Simulated payment provider (random failures) | Resilience4J | Planned |
| `notification-service` | Confirmation emails/SMS | Kafka consumer | Planned |
| `web-frontend` | Event catalog, sign-in, customer booking journey, organiser back-office | Angular 22, nginx | Done for the current back end (see [`web-frontend/README.md`](web-frontend/README.md)) |
| `ai-assistant-service` | Read-only assistant via Telegram | Cloud AI provider + Telegram Bot API (to be confirmed) | Planned |

## Roadmap

Each step is developed on a `feature/step-XX-...` branch and frozen with a `step-XX-...` tag once merged. The numbering follows the cahier des charges.

| Step | Content | Status |
|---|---|---|
| `step-00-setup` | Parent POM, repo structure, CI | Done |
| `step-01-customer-service` | First business service | Done |
| `step-02-gateway-static` | Gateway with static routes | Done |
| `step-03-discovery` | Eureka + load-balanced routing | Done |
| `step-04-event-service` | Second business service | Done |
| `step-05-config` | Config Server | Done |
| `step-06-persistence` | PostgreSQL per service + Flyway migrations | Done |
| `step-07-api-contract` | `/api/v1`, OpenAPI, explicit gateway routes | Done |
| `step-08-security` | Keycloak, JWT, roles | Done |
| `step-09-catalog` | Catalog features (search, pagination) | Partial (text and venue search, pagination, past events hidden; date, category and price filters pending) |
| `step-10-customer-profile` | Customer profile bound to the identity | Done: one profile per Keycloak account, `/me` endpoints, ownership checks |
| `step-11-booking` | `booking-service` + OpenFeign, atomic seat inventory, expiring holds, confirm/cancel | Done |
| `step-12-resilience` | Resilience4J (circuit breaker, retry, time limiter, fallback) | Done |
| `step-13-payment` | Simulated payment service | Planned |
| `step-14-kafka` | Versioned events, outbox, DLT | Planned |
| `step-15-saga` | Saga, idempotency | Partial (idempotent booking creation done; saga pending) |
| `step-16-ticket` | Ticket issuing | Planned |
| `step-17-notification` | `notification-service` | Planned |
| `step-18-observability` | Tracing and metrics | Planned |
| `step-19-mcp-tools` | MCP tool server | Planned |
| `step-20-assistant` | AI assistant | Planned |
| `step-21-telegram-link` | Telegram account linking | Planned |
| `step-22-reports` | Reports | Planned |
| `step-23-web-catalog` | Angular catalog | Done |
| `step-24-web-client` | Angular customer journey | Partial (sign-in, booking, confirm/cancel done; payment and tickets pending) |
| `step-25-web-admin` | Angular back-office | Partial (create, edit, publish, close; organiser event listing pending) |
| `step-26-docs-demo` | Documentation and demo | Planned |

To follow a lesson, check out its tag: `git checkout step-01-customer-service`.

## Security

Keycloak (http://localhost:8180, realm `ticketflow`) manages accounts, sign-in and roles. The web app signs
users in with the authorization code flow and PKCE; every API call then carries a JWT, checked by the
gateway **and** again by each service (signature, issuer, audience `ticketflow-api`, expiry).

| Role | Can |
|---|---|
| visitor (no token) | browse published events, see availability |
| `CUSTOMER` | everything above, plus create and update **their own** profile, and book, see, confirm and cancel **their own** bookings |
| `ORGANIZER` | create, edit, publish and close events |
| `ADMIN` | everything, plus see and change any profile or booking, list and delete customers, list bookings by customer or event |

Anyone can create an account from the web app ("Create account"): new accounts get the `CUSTOMER` role.
The realm also imports three demo users, `customer`, `organizer` and `admin`, whose password is
`KEYCLOAK_DEMO_PASSWORD` from `infra/.env`.

### Ownership (step-10)
A role says *what kind* of user you are; ownership says *whose data* you may touch. Each customer profile
is linked to one Keycloak account through the token's `sub` claim (the account's id), and each booking
records the account that made it.

- The web app no longer sends or remembers a customer number. It asks for "mine": `GET /api/v1/customers/me`
  and `GET /api/v1/bookings/me`.
- To book, booking-service asks customer-service which profile belongs to the caller, forwarding the
  caller's own token. A request for someone else's profile is refused (403).
- Someone else's profile or booking answers **404**, not 403, so its existence is not revealed.
- These checks happen in the services, which know who owns what; the gateway only checks roles.
- Profiles and bookings created before step-10 have no owner. A profile is linked again when its owner
  creates a profile with the same email **and** Keycloak has verified that email; older bookings stay
  visible to administrators only.

## Tech stack

Java 21 · Spring Boot 4 · Spring Cloud 2025.1 · Resilience4J · Keycloak · PostgreSQL ·
Angular 22 · Docker / Docker Compose · Apache Kafka (later) · Spring AI (later)

## Repository structure

    ticketflow/
    ├── docs/            # lessons, ADRs, templates
    ├── infra/           # docker-compose, .env.example, Keycloak realm (keycloak/ticketflow-realm.json)
    ├── config-repo/     # configuration served by the config server
    ├── services/        # one folder per microservice (+ security-common), each with its own README
    └── web-frontend/    # Angular app, served by nginx

Every module is independently runnable and testable, and documents itself in
its own `README.md`.

## Getting started

Prerequisites: JDK 21, Maven (or the included wrapper), Docker. Node.js 24+ only to work on `web-frontend` outside Docker.

    git clone https://github.com/<your-user>/ticketflow.git
    cd ticketflow
    ./mvnw clean verify          # builds and tests every service (Testcontainers needs Docker running)

### Run the whole platform

1. Copy `infra/.env.example` to `infra/.env` and fill in every value: the PostgreSQL credentials, the Keycloak
   database and admin credentials, and `KEYCLOAK_DEMO_PASSWORD`. `infra/.env` is ignored by git; never commit it.
2. Start everything:

        docker compose --env-file infra/.env -f infra/docker-compose.yml up -d --build

   The first start takes a few minutes; Keycloak is the slowest. Docker Compose handles the start order.
3. Open the app and sign in as `customer`, `organizer` or `admin` (or create an account).

| URL | What |
|---|---|
| http://localhost:4200 | Web app |
| http://localhost:8080 | API gateway (`/api/v1/...`) |
| http://localhost:8180/admin | Keycloak admin console (`KEYCLOAK_ADMIN_USER` / `KEYCLOAK_ADMIN_PASSWORD`), realm `ticketflow` |
| http://localhost:8761 | Eureka dashboard |
| http://localhost:8081/swagger-ui.html · [8082](http://localhost:8082/swagger-ui.html) · [8083](http://localhost:8083/swagger-ui.html) | OpenAPI docs of customer, event and booking services (direct ports, not routed by the gateway) |

To stop: same command with `down` instead of `up -d --build`. The data stays in Docker volumes.

### A booking, end to end

1. A customer books seats on a published event. The booking is `PENDING` and **holds** its seats for
   10 minutes (`BOOKING_HOLD_TTL`); seats are taken atomically, so the last seat can never be sold twice.
2. The customer confirms it (`CONFIRMED`) or cancels it (`CANCELLED`, seats released). Confirming stands in
   for payment until `payment-service` exists.
3. A hold that is not confirmed in time becomes `EXPIRED` and its seats go back on sale.
4. Repeating the same booking request with the same `Idempotency-Key` header returns the booking already
   created instead of a second one.

## Who is this for?

Java developers who know Spring Boot basics and want to move into
microservices, and anyone preparing for backend or architecture interviews.

<!--
## Contributing

Contributions, issues and exercises are welcome. A `CONTRIBUTING.md` will be
added soon.
-->

## License

To be defined (MIT recommended for an educational project).

## Author

**AHAIDOUS Khadija**   | [GitHub](https://github.com/kahaidous>) · [LinkedIn](https://www.linkedin.com/in/khadijaahaidous)
