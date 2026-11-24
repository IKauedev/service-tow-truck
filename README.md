# Queue System

Real-time service queue system built with **Spring Boot 3.5 / Java 21** and **Redis**:
tickets, counters and live screens over **Server-Sent Events** and **WebSocket**.

The backend (code, API, error codes) is in English. The screens are in Portuguese and
translate the API's stable error codes.

| Screen                     | Who            | What                                                               |
| -------------------------- | -------------- | ------------------------------------------------------------------ |
| `/totem.html` (kiosk)      | customer       | takes a ticket, sees people ahead and estimated wait, gets a QR code |
| `/senha.html?t=…`          | customer phone | follows the ticket live (WebSocket), is alerted when called, can give up |
| `/painel.html` (display)   | waiting room   | current call and history (SSE), chime and voice                   |
| `/guiche.html` (counter)   | attendant      | call next, recall, start, finish, no-show, transfer, pause        |
| `/admin.html` (management) | admin          | daily report, counters and weights, locations and queues, users   |

Highlights:

- **Several locations**, each with its own queues, counters, numbering (restarts at local
  midnight in the location's time zone) and display board.
- **Weighted selection**: a counter can serve its queues in strict priority or interleaved
  by weight (e.g. 2 priority : 1 general), never leaving a queue starved.
- **Transfers** to another queue or straight to another counter, keeping the ticket's
  code and place.
- **Estimated wait** from recent real service times and how many counters are open.
- **Authentication** with sessions stored in Redis (any instance can serve any request),
  roles ADMIN/ATTENDANT, attendants limited to their locations, CSRF protection.
- **Metrics** for Prometheus (`/actuator/prometheus`) and a daily report shared by all instances.
- Stateless app instances: all state in Redis, events fanned out through Redis pub/sub.

See [docs/PLAN.md](docs/PLAN.md) for the architecture, Redis data model and decisions.

## Run

```bash
ADMIN_PASSWORD='choose-a-strong-one' docker compose up --build
```

Open <http://localhost:8080> and sign in as `admin`. Without `ADMIN_PASSWORD`, a random
password is generated on the first start and printed once in the log. The first start
also creates the location `centro` with queues Preferencial (P), Geral (N) and Retirada (R).

Locally, with only Redis in Docker:

```bash
docker compose up -d redis
ADMIN_PASSWORD='choose-a-strong-one' ./mvnw spring-boot:run
```

Then, in **Gestão**: create counters, then attendant users.

## Test

Integration tests use a real Redis (database 15, wiped before each test):

```bash
docker compose up -d redis
./mvnw verify
```

## Configuration

| Variable          | Default     | Purpose                                                        |
| ----------------- | ----------- | -------------------------------------------------------------- |
| `REDIS_HOST`      | `localhost` |                                                                |
| `REDIS_PORT`      | `6379`      |                                                                |
| `REDIS_PASSWORD`  | (empty)     |                                                                |
| `ADMIN_PASSWORD`  | (generated) | password of the first admin, only used when there are no users |
| `PUBLIC_BASE_URL` | (request)   | base URL in ticket QR codes, e.g. `https://filas.example.com`  |
| `COOKIE_SECURE`   | `false`     | set `true` behind HTTPS                                        |

Other settings are in `src/main/resources/application.yml` under `queue-system`
(default service time, samples used for estimates, display history, stats retention,
initial location).

## API

All under `/api`. Errors are [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) problem
details with `code` (e.g. `COUNTER_PAUSED`) and `args` (e.g. `{"ticket":"N001"}`).
Mutating requests need the `X-XSRF-TOKEN` header with the value of the `XSRF-TOKEN`
cookie (set by `GET /api/auth/me`).

| Method   | Path                                            | Access            |
| -------- | ----------------------------------------------- | ----------------- |
| `GET`    | `/auth/me` · `POST /auth/login` · `POST /auth/logout` | public      |
| `GET`    | `/locations`, `/locations/{loc}`                | public            |
| `PUT`    | `/locations/{loc}` · `DELETE /locations/{loc}`  | admin             |
| `GET`    | `/locations/{loc}/queues` (waiting + estimate)  | public            |
| `POST`   | `/locations/{loc}/tickets` `{"queue":"P"}`      | public (kiosk)    |
| `GET`    | `/locations/{loc}/tickets/{id}` · `DELETE`      | staff of location |
| `GET`    | `/public/tickets/{token}` · `DELETE` · `/qr`    | ticket holder     |
| `GET`    | `/locations/{loc}/counters`, `/counters/{id}`   | staff of location |
| `PUT`    | `/locations/{loc}/counters/{id}` · `DELETE`     | admin             |
| `POST`   | `/locations/{loc}/counters/{id}/call-next` (204 if empty), `recall`, `start`, `finish`, `no-show`, `pause`, `resume` | staff of location |
| `POST`   | `/locations/{loc}/counters/{id}/transfer` `{"toQueue":"R"}` or `{"toCounter":"g2"}` | staff of location |
| `GET`    | `/locations/{loc}/display` · `/display/stream` (SSE) | public       |
| `GET`    | `/locations/{loc}/stats?date=2026-11-24`        | admin             |
| `GET`    | `/users` · `PUT /users/{username}` · `DELETE`   | admin             |

Counter body:

```json
{ "name": "Guichê 1", "strategy": "WEIGHTED",
  "queues": [{ "queue": "P", "weight": 2 }, { "queue": "N", "weight": 1 }] }
```

### Real time

- **SSE**: `GET /api/locations/{loc}/display/stream`: first a `SNAPSHOT` event, then
  every event of the location.
- **WebSocket**: `ws://host/ws?location={loc}`: messages `{"type": "...", "data": {...}}`;
  send `{"type":"ping"}` to get `{"type":"pong"}`.

Event types: `TICKET_ISSUED`, `TICKET_CALLED`, `TICKET_RECALLED`, `SERVICE_STARTED`,
`SERVICE_FINISHED`, `TICKET_NO_SHOW`, `TICKET_CANCELLED`, `TICKET_TRANSFERRED`,
`COUNTER_PAUSED`, `COUNTER_RESUMED`, `COUNTER_UPDATED`.

### Metrics

`/actuator/prometheus` (HTTP Basic, admin): `queue_tickets_issued_total`,
`queue_tickets_closed_total{outcome}`, `queue_tickets_transferred_total`,
`queue_wait_time_seconds`, `queue_service_time_seconds` (histograms), `queue_waiting`
and `queue_realtime_clients{transport}`, all tagged by `location` and `queue`.
Metrics are per instance; sum them in Prometheus.

## Project layout

```
src/main/java/com/queuesystem
├── config      settings, Clock, WebSocket endpoint
├── domain      Ticket, Counter, Location, User, state machine, wait estimator, error codes
├── redis       repositories, waiting lines (Lua), display board, stats, counter lock
├── realtime    Redis pub/sub listener, SSE and WebSocket broadcasters
├── security    Spring Security, users, per-location access
├── service     tickets, counters, locations, users, stats, metrics, bootstrap
└── web         REST controllers, QR codes, error handling
src/main/resources
├── redis/pop-next.lua   atomic "call next" (strict or weighted)
└── static/              screens (Portuguese, plain HTML + JS, no build step)
```
