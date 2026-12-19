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
- **Event-driven architecture**: asynchronous messaging with Apache Kafka
- **Distributed transactions**: Saga pattern, Outbox pattern, idempotency
- **Containerization**: Docker and Docker Compose
- **AI integration** *(later)*: natural-language search and RAG assistant with Spring AI

## Architecture

All six currently implemented microservices are wired into the parent Maven build (`pom.xml`), Docker Compose (`infra/docker-compose.yml`), and GitHub Actions CI (`.github/workflows/ci.yml`), with dedicated PostgreSQL databases and Flyway migrations for the three persistence services.

| Module | Role | Key technology | Status |
|---|---|---|---|
| `customer-service` | Customer profiles (CRUD) | Spring Web, JPA, PostgreSQL, Flyway | Done |
| `api-gateway` | Single entry point, Eureka & explicit routing | Spring Cloud Gateway | Done |
| `discovery-server` | Service registry | Eureka | Done |
| `event-service` | Events catalog (create, publish, close) | Spring Web, JPA, PostgreSQL, Flyway | Done |
| `config-server` | Centralized configuration | Spring Cloud Config | Done |
| `booking-service` | Booking creation & event lookup (seat locking planned) | Spring Web, JPA, PostgreSQL, Flyway, OpenFeign, Resilience4J | Done (core) |
| `payment-service` | Simulated payment provider (random failures) | Resilience4J | Planned |
| `notification-service` | Confirmation emails/SMS | Kafka consumer | Planned |
| `web-frontend` | Event catalog, customer booking journey, organiser back-office | Angular 22, nginx | In progress (see [`web-frontend/README.md`](web-frontend/README.md)) |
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
| `step-08-security` | Keycloak, JWT, roles | Planned |
| `step-09-catalog` | Catalog features (search, pagination) | Partial (text and venue search, pagination done; date, category and price filters pending) |
| `step-10-customer-profile` | Customer profile bound to the identity | Planned |
| `step-11-booking` | `booking-service` + OpenFeign | Done |
| `step-12-resilience` | Resilience4J (circuit breaker, retry, time limiter, fallback) | Done |
| `step-13-payment` | Simulated payment service | Planned |
| `step-14-kafka` | Versioned events, outbox, DLT | Planned |
| `step-15-saga` | Saga, idempotency | Planned |
| `step-16-ticket` | Ticket issuing | Planned |
| `step-17-notification` | `notification-service` | Planned |
| `step-18-observability` | Tracing and metrics | Planned |
| `step-19-mcp-tools` | MCP tool server | Planned |
| `step-20-assistant` | AI assistant | Planned |
| `step-21-telegram-link` | Telegram account linking | Planned |
| `step-22-reports` | Reports | Planned |
| `step-23-web-catalog` | Angular catalog | Planned |
| `step-24-web-client` | Angular customer journey | Planned |
| `step-25-web-admin` | Angular back-office | Planned |
| `step-26-docs-demo` | Documentation and demo | Planned |

To follow a lesson, check out its tag: `git checkout step-01-customer-service`.
Start order with Docker Compose is handled for you: `config-server`, `discovery-server`, then the business services (`customer-service`, `event-service`, `booking-service`, `api-gateway`), then `web-frontend` (http://localhost:4200).

Once running, each business service documents its API (OpenAPI / Swagger UI):
[customer](http://localhost:8081/swagger-ui.html) · [event](http://localhost:8082/swagger-ui.html) · [booking](http://localhost:8083/swagger-ui.html).

## Tech stack

Java 21 · Spring Boot 4 · Spring Cloud 2025.1 · Resilience4J · Apache Kafka ·
PostgreSQL · Docker / Docker Compose · Spring AI (later)

## Repository structure

    ticketflow/
    ├── docs/            # lessons, ADRs, templates
    ├── infra/           # docker-compose and infrastructure config
    ├── config-repo/     # configuration served by the config server
    └── services/        # one folder per microservice, each with its own README

Every module is independently runnable and testable, and documents itself in
its own `README.md`.

## Getting started

Prerequisites: JDK 21, Maven (or the included wrapper), Docker. Node.js 24+ only to work on `web-frontend` outside Docker.

    git clone https://github.com/<your-user>/ticketflow.git
    cd ticketflow
    mvn clean verify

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
