# web-frontend

Angular single-page app for TicketFlow: the public catalogue, the customer booking journey and
a first organiser back-office (RF-08, roadmap steps 23–25).

## Role and dependencies

| | |
|---|---|
| Framework | Angular 22 (standalone components, signals, zoneless), TypeScript 6 |
| Talks to | `api-gateway` only, under `/api` on the app's own origin |
| Runtime image | `nginxinc/nginx-unprivileged` (non-root, port 8080) |
| Tests | Vitest via `ng test` |

The browser never calls a service directly. `ng serve` proxies `/api` to the gateway
(`proxy.conf.json`), and in Docker nginx does the same (`nginx.conf`). Because the app and the API share an
origin, the gateway needs no CORS rules.

## Views

| Route | View | Calls |
|---|---|---|
| `/events` | Catalogue: published events, text search, venue filter and pages (all server-side) | `GET /api/v1/events?q=&venue=&page=`, `GET /api/v1/events/venues` |
| `/events/:id` | Event detail, availability and booking form | `GET /api/v1/events/{id}`, `GET /api/v1/bookings/booked-seats?eventId=`, `POST /api/v1/bookings` |
| `/bookings` | My bookings | `GET /api/v1/bookings?customerId=&page=` |
| `/bookings/:id` | Booking status | `GET /api/v1/bookings/{id}`, `GET /api/v1/events/{id}` |
| `/profile` | Create/update profile, or reuse one by customer number | `POST/PUT/GET /api/v1/customers` |
| `/admin/events` | Back-office list: publish, close | `GET /api/v1/events`, `GET /api/v1/events/admin/{id}`, `POST /api/v1/events/{id}/publish\|close` |
| `/admin/events/new`, `/admin/events/:id/edit` | Event form | `GET /api/v1/events/admin/{id}`, `POST /api/v1/events`, `PUT /api/v1/events/{id}` |

## Run it

With the back end running (Docker Compose or `mvn spring-boot:run` per service), from this folder:

    npm ci
    npm start            # http://localhost:4200, /api proxied to http://localhost:8080

Everything through Docker Compose, from the repository root:

    docker compose --env-file infra/.env -f infra/docker-compose.yml up --build
    # app: http://localhost:4200

## Test and build

    npm test -- --watch=false   # unit tests (contracts, error mapping, session, dates)
    npm run build               # production bundle in dist/web-frontend/browser

CI runs both on every push and pull request (`.github/workflows/ci.yml`, job `web-frontend`).

## Signing in

Keycloak (http://localhost:8180, realm `ticketflow`) handles sign-in. The app uses the authorization
code flow with PKCE as the public client `ticketflow-web`; no client secret exists in the browser.
`src/app/core/auth/` holds the flow (`auth.ts`), the interceptor that adds the access token to API calls
only, and the route guards (`/bookings`, `/profile`: signed in; `/admin`: ORGANIZER or ADMIN).
The guards only improve the experience: the gateway and the services check the token on every call.

The realm imports three demo users, `customer`, `organizer` and `admin`, whose password is
`KEYCLOAK_DEMO_PASSWORD` from `infra/.env`. Anyone can also create an account ("Create account");
new accounts get the CUSTOMER role.

## Design decisions

- **API contracts**: `src/app/core/api/models.ts` mirrors the Java DTO records. Change them together.
  Each service publishes its OpenAPI contract at `/v3/api-docs`, from which this file could be generated.
- **Errors**: every service answers with RFC 9457 `ProblemDetail`. `toApiError` turns it into a message a
  person can act on: offline, unavailable (502/503/504, circuit breaker open), sign in needed (401),
  not allowed (403), not found, conflict (409), expired (410), invalid (400). Pages show it with a retry button where retrying is safe.
- **Degraded mode (RF-12)**: when `event-service` is down, `booking-service` still answers with a null
  event title. The UI keeps listing bookings and says that names are temporarily missing.
- **Safe booking retries**: each booking attempt sends an `Idempotency-Key` header, so a retry or a double
  submit of the same attempt returns the booking already created instead of a second one.
- **Holds and confirmation**: a new booking is `PENDING` and holds its seats for 10 minutes. Its page shows a
  countdown with **Confirm booking** and **Cancel**; a hold that runs out becomes `EXPIRED` and offers to
  book again. Confirming stands in for payment until payment-service exists.
- **Correlation id**: every request carries an `X-Correlation-Id` header, ready for gateway and service logs
  (observability step 18).
- **Accessibility**: keyboard-usable, skip link, labelled fields, errors tied to inputs with
  `aria-describedby`, status text never conveyed by color alone, reduced-motion support.

## Known limits (waiting on the back end)

These are deliberate stopgaps. Each one goes away when the matching back-end step lands.

| Limit | Why | Removed by |
|---|---|---|
| The customer profile is not linked to the Keycloak account: the device remembers a customer number | Ownership checks (a customer sees only their own data) | step-10 |
| Drafts and closed events appear in the back-office only if created or opened in this browser | `GET /api/v1/events` returns only PUBLISHED events | an organiser listing endpoint |
| The customer confirms a held booking with a button; no payment is taken | No payment-service yet | step-13 payment, step-15 saga |
| Prices are shown in EUR | The API sends amounts without a currency | `APP_CONFIG.currency` in `core/api/api-config.ts` |

## Exercises

1. Keep the search text and page number in the URL, so a catalogue search can be shared or reloaded.
2. Show the `X-Correlation-Id` of a failed request in the error panel, so a user can quote it.
3. When payment-service exists, poll `GET /api/v1/bookings/{id}` on the status page while the booking is `PENDING`.
