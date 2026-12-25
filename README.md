# Real-Time Collaborative Document Editor

A Google Docs-style editor: several people edit the same document at once, with live cursors,
presence avatars, offline editing, and version history with restore.

**Stack:** Spring Boot 4 · WebSocket (STOMP) · Redis Pub/Sub · PostgreSQL · React · Yjs (CRDT) · Quill

## Architecture

```
 Browser A (Quill + Yjs)                                Browser B (Quill + Yjs)
        │  ws://…/ws?token=JWT                                 │
        ▼                                                      ▼
 ┌──────────────────┐   publish    ┌─────────┐   publish  ┌──────────────────┐
 │ Spring Boot  #1  │ ───────────► │  Redis  │ ◄───────── │ Spring Boot  #2  │
 │ STOMP broker     │ ◄─────────── │ Pub/Sub │ ─────────► │ STOMP broker     │
 └────────┬─────────┘   subscribe  └─────────┘  subscribe └────────┬─────────┘
          │                                                        │
          └─────────────────────►  PostgreSQL  ◄───────────────────┘
                     update log (seq-numbered) + snapshots + versions
```

### How an edit flows

1. Quill → `y-quill` → a Yjs update (binary) is produced locally. Keystrokes within 50 ms are merged
   into one message with `Y.mergeUpdates`.
2. The client sends it to `/app/documents/{id}/update`.
3. The server appends it to the document's update log in PostgreSQL. A per-document **sequence
   number** is assigned under a row lock (`SELECT … FOR UPDATE`), so the log is gap-free and its
   order matches commit order.
4. Only after the commit is the update published to Redis (`collab:doc:{id}`). **Every** instance,
   including the sender's, receives it and forwards it to its local subscribers of
   `/topic/documents/{id}`. Because Redis is the only delivery path, no one gets a message twice,
   and users on different instances stay in sync.
5. Each client applies the update with Yjs. CRDTs merge concurrent edits in any order without conflicts.

The server is **CRDT-agnostic**: it orders, stores and relays Yjs updates as opaque bytes and never
decodes them. All merge logic runs in Yjs on the clients
([`StompYjsProvider.js`](collaborative-editor-frontend/src/collab/StompYjsProvider.js)).

### Key design decisions

| Problem | Solution |
|---|---|
| Conflicting concurrent edits | Yjs CRDT: every replica converges to the same state regardless of message order |
| Offline edits | The editor keeps working offline, and edits are also stored in IndexedDB. On reconnect the client downloads the server state, computes a diff against the server's **state vector**, and pushes only what the server is missing |
| Missed messages (e.g. a Redis hiccup) | Every broadcast carries its `seq`. A client that receives `n+2` after `n` fetches the missing range (`GET /state?afterSeq=n`) |
| Race between subscribing and loading | The client waits until it receives its own presence message back (which proves the subscription is live) before downloading the state |
| Slow loading as the update log grows | Every N updates the server asks a client for a compacted snapshot (`Y.encodeStateAsUpdate`) tagged with `baseSeq`. Loading = latest snapshot + updates with `seq > baseSeq`. Old log rows are kept, so this bounds load time, not storage |
| Version history and restore | Snapshots double as versions (automatic and named). A restore is a **new edit** that replaces the content, so history is never rewritten, and the current state is saved as a version before restoring |
| Live cursors and presence | `y-protocols` awareness relayed through the same topic. It is ephemeral, so it is never persisted |
| Horizontal scaling | A stateless JWT plus Redis Pub/Sub between instances. Any instance can serve any user |

### Security

- **JWT checked during the WebSocket handshake** (`JwtHandshakeInterceptor`): browsers can't set
  headers on a WebSocket upgrade, so the token travels as `?token=`. Invalid or missing tokens get
  HTTP 401 and the socket is never opened.
- **Per-document authorization of STOMP frames** (`StompAuthorizationInterceptor`): SUBSCRIBE requires
  membership (one DB check, then cached on the WebSocket session). SEND is only allowed to documents
  authorized on that session. Direct SENDs to `/topic/**`, which would bypass the server, are rejected.
- Sharing model: "anyone with the link can edit". Opening the link adds you as a collaborator.

## Running locally

Prerequisites: Java 17+, Node 18+ (Node 22 for the e2e test), Docker.

```bash
# 1. Postgres + Redis (credentials come from .env: POSTGRES_DB, POSTGRES_USER, POSTGRES_PASSWORD, REDIS_PASSWORD)
docker compose up -d

# 2. Backend (http://localhost:8080)
cd collaborative-editor-backend
./mvnw spring-boot:run

# 3. Frontend (http://localhost:3000)
cd collaborative-editor-frontend
npm install
npm start
```

### Two instances (horizontal scaling)

Fully in Docker, with 2 backends behind an nginx load balancer on port 8080:

```bash
docker compose --profile cluster up -d --build
```

If port 8080 is in use, set another one: `LB_PORT=8090 docker compose --profile cluster up -d --build`.
When one backend stops, its clients reconnect to the other through nginx within a few seconds, and edits
made in between are merged (try `docker compose --profile cluster stop backend-1` while typing).

Or locally: run a second backend with `SERVER_PORT=8081`, and a second frontend pointed at it with
`REACT_APP_API_URL=http://localhost:8081 PORT=3001 npm start`. Edits made in one browser appear in the
other through Redis.

## Tests

```bash
# Backend unit tests: JWT, handshake auth, STOMP authorization, sequencing/snapshot rules
cd collaborative-editor-backend && ./mvnw test

# End-to-end protocol test with two users on two different instances
# (start both with SNAPSHOT_EVERY_UPDATES=5 to exercise snapshots)
cd collaborative-editor-frontend
npm run test:e2e -- http://localhost:8080 http://localhost:8081
```

The e2e test drives the real `StompYjsProvider` and checks: cross-instance sync, presence and cursors,
40 concurrent inserts at the same position, offline edits merging on reconnect, recovery of a dropped
message, a 200 KB paste, loading from a snapshot, version restore, and the security rules.

## API

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/api/auth/register`, `/api/auth/login` | Get a JWT |
| GET / POST | `/api/documents` | List my documents / create one |
| GET | `/api/documents/{id}` | Open (joins as collaborator) |
| GET | `/api/documents/{id}/state[?afterSeq=n]` | Latest snapshot + following updates, or the updates after `n` |
| GET / POST | `/api/documents/{id}/versions` | List versions / save a snapshot |
| GET | `/api/documents/{id}/versions/{versionId}` | A version's content |
| STOMP SUB | `/topic/documents/{id}` | Updates, presence, snapshot events |
| STOMP SEND | `/app/documents/{id}/update`, `/app/documents/{id}/awareness` | Send an edit / cursor |

## Trade-offs and next steps

- **JWT in the WebSocket URL** can end up in proxy access logs. Next step: exchange the JWT for a
  short-lived, single-use WebSocket ticket. A JWT can't be revoked before it expires, so it should
  stay short-lived (a Redis blacklist is an option for logout).
- **Snapshots are computed by a client** because the server doesn't run Yjs and can't check them. A buggy
  or malicious editor could upload an incomplete snapshot, and new clients would start from it. The full
  update log is kept, so the real state can be rebuilt. A server-side Yjs port (e.g. `y-crdt`) would let the
  server build snapshots itself.
- **The update log is never pruned**, so storage grows with every edit. Next step: delete or archive rows
  that are older than a server-verified snapshot.
- **One DB write per update batch** under a per-document row lock. This is fine at document scale, but
  very hot documents would need write batching or an append-only log (e.g. Redis Streams/Kafka) in front of Postgres.
- **Every instance receives every document's events.** The next step is per-document Redis channels that an
  instance subscribes to only while it has local subscribers.
- **Schema via `ddl-auto=update`.** Instances starting at the same moment race to create tables.
  Flyway migrations would fix this.
