# Plan and architecture

Real-time service queue system: customers take tickets at a kiosk, attendants call them
from counters, the waiting room sees each call live, and customers can follow their
ticket on their phone.

## Architecture

```
 Kiosk ──┐                          ┌───────────────── Redis ─────────────────┐
 Phone ──┤                          │ hashes   tickets, counters               │
Counter ─┼─ HTTP ─► Spring Boot ───►│ zsets    waiting lines (per queue and    │
Display ─┤          instance(s)     │          per counter for transfers)      │
 Admin ──┘   ▲                      │ lists    latest calls, service times     │
             │                      │ hashes   daily stats                     │
             └─ SSE / WebSocket ◄───│ pub/sub  qs:events                       │
                                    │ sessions Spring Session                  │
                                    └──────────────────────────────────────────┘
```

1. A command (issue, call next, transfer…) changes state in Redis.
2. The service publishes a `QueueEvent` on `qs:events`.
3. Every instance receives it and pushes it to its own SSE and WebSocket clients of that
   location.

Sessions are also in Redis, so no sticky sessions are needed anywhere.

### Decisions

- **Backend in English, screens in Portuguese.** The API returns a stable `code` and
  `args` in every error; the screens own the Portuguese wording. Location and queue
  names are data, configured in Portuguese.
- **Location-scoped keys with a hash tag** (`qs:{centro}:…`): all keys of a location are
  in the same Redis Cluster slot, so the Lua script can touch several of them atomically.
- **"Call next" is one Lua script** (`pop-next.lua`): it takes the counter's transferred
  tickets first, then the counter's queues by strict priority or smooth weighted
  round-robin. Two counters never get the same ticket.
- **Weighted round-robin skips empty queues**, so a counter never idles while someone
  waits, and with weights P=2, N=1 the order is P, N, P, P, N, P…
- **Transfers keep the original issue time** as the score, so a transferred customer
  does not go to the end of the line.
- **SSE for screens, WebSocket for the customer page.** SSE is simplest for one-way
  updates. The WebSocket is plain (no STOMP), so any client can use it.
- **The customer page uses a secret token** (in the QR code), never the ticket id. The
  token is not in events or in the ticket JSON.
- **Estimate** = tickets ahead × average of the last 50 service times ÷ open counters
  serving that queue (5 min default before there is data). It is an approximation:
  counters serving several queues and weights are not modelled.
- **Two kinds of metrics**: Micrometer/Prometheus per instance for monitoring, and
  daily counters in Redis for the admin report (shared by all instances).

### Redis keys

| Key                                    | Type   | Content                                     |
| -------------------------------------- | ------ | ------------------------------------------- |
| `qs:locations`                         | set    | location ids                                |
| `qs:{loc}:location`                    | string | location JSON (name, zone, queues)          |
| `qs:{loc}:seq:{queue}:{yyyyMMdd}`      | string | daily counter (`INCR`), 2-day TTL           |
| `qs:{loc}:ticket:{id}`                 | hash   | ticket, 2-day TTL                           |
| `qs:{loc}:waiting:{queue}`             | zset   | waiting ticket ids, score = issue time      |
| `qs:{loc}:waiting-counter:{counter}`   | zset   | tickets transferred to a counter            |
| `qs:{loc}:counters`                    | set    | counter ids                                 |
| `qs:{loc}:counter:{id}`                | hash   | counter (queues with weights, status…)      |
| `qs:{loc}:counter:{id}:wrr`            | hash   | weighted round-robin state                  |
| `qs:{loc}:counter:{id}:lock`           | string | 5 s operation lock                          |
| `qs:{loc}:display`                     | list   | latest calls (JSON), newest first           |
| `qs:{loc}:service-times:{queue}`       | list   | last service times (ms)                     |
| `qs:{loc}:stats:{yyyyMMdd}`            | hash   | daily counters per queue                    |
| `qs:token:{token}`                     | string | `loc/ticketId` for the customer page        |
| `qs:users`, `qs:user:{username}`       | set, string | staff accounts (BCrypt hashes)         |
| `qs:events`                            | pubsub | `QueueEvent` JSON                           |
| `qs:session:*`                         | —      | Spring Session                              |

### Ticket lifecycle

```
           ┌──────────── transfer ◄──────────────┐
           ▼                                     │
WAITING ──call──► CALLED ──start──► IN_SERVICE ──finish──► FINISHED
   │                 ├──────────────finish──────────────────▲
   │                 └──no-show──► NO_SHOW
   └──cancel──► CANCELLED
```

## Phases

### Phase 1: core ✅

- [x] Tickets per queue with daily numbering; counters; call, recall, start, finish, no-show
- [x] Atomic call-next (Lua), per-counter lock, Redis pub/sub → SSE
- [x] Docker, docker compose, CI with Redis, Maven wrapper

### Phase 2: fairness and operations ✅

- [x] Weighted interleaving per counter (alongside strict priority)
- [x] Transfer to another queue or to another counter
- [x] Pause/resume a counter
- [x] Estimated waiting time from recent service times

### Phase 3: real time and customers ✅

- [x] WebSocket endpoint (`/ws?location=`) alongside SSE, with ping/pong
- [x] Customer page that follows the ticket live, QR code at the kiosk, give-up button

### Phase 4: production readiness ✅

- [x] Authentication (Spring Security + Spring Session Redis), ADMIN/ATTENDANT roles,
      per-location access, CSRF, first admin bootstrap
- [x] Multiple locations, each with queues, time zone, counters and board
- [x] Micrometer/Prometheus metrics and a daily report in the admin screen

### Next ideas

- [ ] Rate limiting on ticket issuing (kiosk is public)
- [ ] Ticket printing (ESC/POS) at the kiosk
- [ ] Login lockout after repeated failures; password change screen
- [ ] Historical reports beyond one day (export CSV)
- [ ] Estimate that models counters serving several queues and their weights
- [ ] Load test with many SSE/WebSocket clients
