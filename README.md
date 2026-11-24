# Queue System

Real-time service queue system built with **Spring Boot 3.5 / Java 21** and **Redis**:
tickets, counters and a live display board pushed over **Server-Sent Events**.

- **Kiosk** (`/kiosk.html`): customers pick a service and get a ticket (`P001`, `N014`…).
- **Counter** (`/counter.html`): attendants call the next ticket, recall, start, finish or mark no-show.
- **Display board** (`/display.html`): big screen for the waiting room, with chime and voice.

All state lives in Redis, and events are fanned out through Redis pub/sub, so you can run
several app instances behind a load balancer. See [docs/PLAN.md](docs/PLAN.md) for the
architecture, data model and roadmap.

## Run

With Docker:

```bash
docker compose up --build
```

Or locally (needs a Redis on `localhost:6379`):

```bash
docker compose up -d redis
./mvnw spring-boot:run
```

Then open <http://localhost:8080>.

## Test

Integration tests use a real Redis (database 15, wiped before each test):

```bash
docker compose up -d redis
./mvnw verify
```

Set `REDIS_HOST` / `REDIS_PORT` to use another server.

## Configuration

`src/main/resources/application.yml`:

```yaml
queue-system:
  zone: America/Sao_Paulo   # ticket numbers restart at local midnight
  display-history: 10       # calls kept on the display board
  queues:
    - code: P
      name: Priority
    - code: N
      name: General
```

| Variable         | Default     |
| ---------------- | ----------- |
| `REDIS_HOST`     | `localhost` |
| `REDIS_PORT`     | `6379`      |
| `REDIS_PASSWORD` | (empty)     |

## API

| Method   | Path                              | Description                                             |
| -------- | --------------------------------- | ------------------------------------------------------- |
| `GET`    | `/api/queues`                     | Queues and how many tickets are waiting                 |
| `POST`   | `/api/tickets`                    | Issue a ticket: `{"queue":"P"}` → 201                   |
| `GET`    | `/api/tickets/{id}`               | Ticket and tickets ahead                                |
| `DELETE` | `/api/tickets/{id}`               | Cancel a waiting ticket                                 |
| `GET`    | `/api/counters`                   | All counters with their current ticket                  |
| `PUT`    | `/api/counters/{id}`              | Create/update: `{"name":"Desk 1","queues":["P","N"]}`   |
| `DELETE` | `/api/counters/{id}`              | Remove a counter (must be idle)                         |
| `POST`   | `/api/counters/{id}/call-next`    | Call the next ticket (204 when nobody is waiting)       |
| `POST`   | `/api/counters/{id}/recall`       | Call the current ticket again                           |
| `POST`   | `/api/counters/{id}/start`        | Mark the current ticket as in service                   |
| `POST`   | `/api/counters/{id}/finish`       | Finish the current ticket                               |
| `POST`   | `/api/counters/{id}/no-show`      | Customer did not show up                                |
| `GET`    | `/api/display`                    | Latest calls and queue sizes                            |
| `GET`    | `/api/display/stream`             | SSE stream: `SNAPSHOT`, then every event live           |

A counter's `queues` list is its priority order: `["P","N"]` always serves a waiting
priority ticket before a general one; inside a queue the oldest ticket goes first.

Errors are [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) problem details:
404 for unknown ticket/counter/queue, 409 for an operation not allowed in the current state.

### Events

`TICKET_ISSUED`, `TICKET_CALLED`, `TICKET_RECALLED`, `SERVICE_STARTED`,
`SERVICE_FINISHED`, `TICKET_NO_SHOW`, `TICKET_CANCELLED`. Each carries the ticket, the
counter (when there is one), the queue sizes and a timestamp.

```bash
curl -N http://localhost:8080/api/display/stream
```

## Project layout

```
src/main/java/com/queuesystem
├── config      settings (queues, time zone) and the Clock bean
├── domain      Ticket, Counter, TicketStatus (state machine), events
├── redis       repositories, waiting line (Lua), display board, counter lock
├── realtime    Redis pub/sub publisher/listener and SSE broadcaster
├── service     TicketService (kiosk) and CounterService (attendants)
└── web         REST controllers and error handling
```
