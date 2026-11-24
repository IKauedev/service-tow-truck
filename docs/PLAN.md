# Plan

Real-time service queue system: customers take tickets at a kiosk, attendants call them
from counters, and a display board shows each call live.

## Goals

- Issue tickets per queue (service type) with readable codes (`P007`) that restart every day.
- Counters call the next ticket following their own priority order, with no ticket ever
  given to two counters, even with several app instances.
- Display board and counters update instantly, without polling.
- All state in Redis, so app instances are stateless and can scale horizontally.

## Architecture

```
 Kiosk ─┐                         ┌──────────── Redis ────────────┐
Counter ─┼─ HTTP ─► Spring Boot ─►│ hashes   tickets, counters    │
Display ─┘   ▲        instance(s) │ zsets    waiting line / queue │
             │                    │ list     latest calls         │
             └── SSE ◄── pub/sub ◄│ channel  qs:events            │
                                  └───────────────────────────────┘
```

1. A command (issue, call next, finish…) changes state in Redis.
2. The service publishes a `QueueEvent` on the Redis channel `qs:events`.
3. Every instance receives it and pushes it to its own SSE clients.

Because events go through Redis, a browser connected to instance A sees a call made on
instance B. No sticky sessions are needed.

### Why SSE first (and WebSocket later)

Clients mostly *receive* updates; commands are plain HTTP calls. SSE covers that with
automatic reconnection, works through most proxies, and needs no extra protocol (STOMP).
WebSocket is planned (phase 3) for clients that need two-way messaging on one connection.

### Redis data model

| Key                            | Type   | Content                                      |
| ------------------------------ | ------ | -------------------------------------------- |
| `qs:seq:{queue}:{yyyyMMdd}`    | string | daily counter (`INCR`), expires after 2 days |
| `qs:ticket:{id}`               | hash   | ticket fields, expires after 2 days          |
| `qs:waiting:{queue}`           | zset   | waiting ticket ids, score = issue time       |
| `qs:counter:{id}`              | hash   | counter name, queues, current ticket         |
| `qs:counters`                  | set    | all counter ids                              |
| `qs:counter:{id}:lock`         | string | 5 s lock while a counter operation runs      |
| `qs:display:calls`             | list   | latest calls (JSON), newest first            |
| `qs:events`                    | pubsub | `QueueEvent` JSON                            |

"Call next" runs a Lua script (`pop-next.lua`) that `ZPOPMIN`s the first non-empty
queue in the counter's priority order, atomically.

### Ticket lifecycle

```
WAITING ──call──► CALLED ──start──► IN_SERVICE ──finish──► FINISHED
   │                 ├──────────────finish──────────────────▲
   │                 └──no-show──► NO_SHOW
   └──cancel──► CANCELLED
```

## Phases

### Phase 1 — Core (done in this first version)

- [x] Spring Boot 3.5 / Java 21 project, Maven wrapper, Dockerfile, docker compose, CI
- [x] Queues configured in `application.yml`
- [x] Issue, view, cancel tickets; tickets ahead; daily numbering by local time zone
- [x] Counters: create/update/delete, call next, recall, start, finish, no-show
- [x] Strict priority between queues per counter; FIFO inside each queue
- [x] Atomic "call next" (Lua) and per-counter lock against double clicks
- [x] Redis pub/sub → SSE fan-out, snapshot on connect, heartbeat every 15 s
- [x] Error responses as RFC 9457 problem details
- [x] Kiosk, counter and display pages (plain HTML + JS, no build step)
- [x] Unit tests (state machine) and integration tests with real Redis (flow, priority,
      concurrency, SSE end to end)

### Phase 2 — Fairness and operations

- [ ] Weighted interleaving (e.g. 2 priority : 1 general) instead of strict priority,
      so general tickets are not starved
- [ ] Transfer a ticket to another queue or counter
- [ ] Pause/resume a counter
- [ ] Daily reset job and archive of finished tickets (for reports)
- [ ] Estimated waiting time from recent service times

### Phase 3 — Real-time and clients

- [ ] WebSocket (STOMP) endpoint alongside SSE
- [ ] Per-counter event stream (`/api/counters/{id}/stream`)
- [ ] Customer page to follow one ticket (QR code on the printed ticket)
- [ ] Ticket printing at the kiosk (ESC/POS)

### Phase 4 — Production readiness

- [ ] Authentication for counters and admin (Spring Security, roles)
- [ ] Multiple locations/branches (key prefix per location)
- [ ] Metrics (Micrometer: tickets issued, waiting time, service time) and dashboards
- [ ] Rate limiting on ticket issuing
- [ ] Redis Sentinel/Cluster support (hash tags on keys used by Lua scripts)
- [ ] Load test with many SSE clients
