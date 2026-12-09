# system-design-100
## Code layout

The URL shortener's Java code is grouped by responsibility under
`com.sd100.shortener`: `api` contains HTTP endpoints, `config` contains
application configuration, `domain` contains persisted models, `repository`
contains data access, `service` contains business logic, and `util` contains
shared utilities. The Spring Boot application class stays at the package root
so component scanning includes each package.

## Design notes

### Requirements
- Functional: shorten a URL, redirect a code to its URL, optional custom alias, optional expiry.
- Non-functional: fast redirects, read-heavy (~100 reads per write), codes hard to guess (not yet done).

### Estimates (assume 100M new URLs/day)
- Writes ≈ 1,160/s, reads ≈ 116,000/s → caching is essential at scale.
- 5 years ≈ 183B URLs × ~500 bytes ≈ 91 TB.
- 7 base62 chars = 62^7 ≈ 3.5 trillion codes → enough.

### Short-code strategy
- Postgres sequence → Base62. Simple, no collisions between generated codes.
- Trade-off: codes are sequential and guessable (/2, /3, /4). Fix later by
  scrambling the id before encoding.
- Sequence gaps (/1 was skipped) are normal: nextval is never rolled back.

### Schema decisions
- `code` is the primary key, not a numeric id → custom aliases are stored as-is.
  With a numeric id, an alias decoded to number X collides when the sequence reaches X.
- `long_url VARCHAR(2048)`: real URLs exceed 100 chars.
- `TIMESTAMPTZ` + Java `Instant`: stores an exact moment, safe across IST/UTC.
- `created_at` set in Java: Hibernate inserts NULL explicitly, so the DB default never fires.

### API
- POST /api/v1/urls → 201 | 400 bad alias | 409 alias taken
- GET /{code} → 302 | 404 unknown | 410 expired
- 302 not 301: browsers cache 301 forever, so we'd lose click analytics and couldn't change/expire links.
- 4xx = client's fault, 5xx = server's fault (409 Conflict, not 501).

### What breaks at 10x / 100x
- 10x (~1M reads/s at peak): one Postgres can't serve every redirect → add a Redis cache (Day 44), read replicas.
- 100x: one DB can't hold or write it all → shard by code (Day 50), ID ranges per server instead of one sequence.
- Viral link → hot key on one cache node → local in-process cache / replicate hot keys.

### Staff follow-up: custom aliases and collisions
- Alias and generated codes share one keyspace (the `code` column), protected by the primary key.
- Taken alias → 409. Generated code that matches an existing alias → skip it (`while existsById`).
- Remaining race: two requests for the same alias at the same moment. Both pass `existsById`,
  one insert fails on the primary key → catch `DataIntegrityViolationException` and return 409.
- Future: reserve alias rules (min length, blocklist of offensive/brand words), abuse/phishing checks.
