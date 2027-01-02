# AGENTS.md

Instructions for AI coding agents and humans working in this repository. `CLAUDE.md` is a symlink to this file. Edit `AGENTS.md`.

## Project

This is the team project for the FTN course "Sistemi elektronskog plaćanja" (team 15). It consists of **three independent systems** that talk to each other only over HTTP APIs:

| System | Dir | Java package | Backend | Vite | Postgres (host) | Compose profile |
| --- | --- | --- | --- | --- | --- | --- |
| Bank | `bank/` | `rs.ac.uns.sep.team15.bank` | 8081 | 5171 | 5431 | `bank` |
| Parking (merchant) | `parking_system/` | `rs.ac.uns.sep.team15.parkingsystem` | 8082 | 5172 | 5432 | `parking` |
| Payment Service Provider | `payment_processor/` | `rs.ac.uns.sep.team15.psp` | 8083 | 5173 | 5433 | `payment-processor` |

Each system has a `backend/` (Spring Boot 4.1, Java 21, Maven wrapper, JPA, Flyway, PostgreSQL, Lombok) and a `frontend/` (React 19, Vite 8, Tailwind 4, ESLint, plain JSX). The bank's customer mobile app is a standalone Expo Go / TypeScript scaffold in `bank/mobile` using the Bank customer API and IPS payments (ADRs 0007 and 0025). PSP payment-method plugin services do not exist yet.

**Read `docs/README.md` before starting a feature.** It indexes the specification, diagrams, decisions (ADRs), API contracts, feature docs, the PCI DSS mapping and open questions, and says who owns what.

## How to work

### Correctness comes first

- Read the code and the relevant docs before changing anything. Check the spec (`docs/SEP - Specifikacija 2026_2027.pdf`) when requirements are unclear, and the ADRs in `docs/decisions/` before re-deciding something.
- Never report work as done without running the relevant tests, lint and build (see [Commands](#commands)) and reading their output. If something could not be verified, say so explicitly.
- Do not guess APIs, library behavior or config keys. Check the code, the docs for the installed version, or run it.
- If a requirement is ambiguous or conflicts with an ADR or contract, stop and ask, or record it in `docs/open-questions.md`. Do not silently pick an interpretation.

### Write the least code that fully solves the task

- **YAGNI.** Build what the task needs now. No speculative features, options, flags, config properties, extension points, interfaces with one implementation, generic "frameworks" or "for later" code.
- Reuse what already exists in the system, then the standard library and Spring, then already installed dependencies. Do not add a dependency for something a few lines can do. Every new dependency must be justified in the PR description.
- Before hand-writing non-trivial plumbing, ask whether a well-maintained library already solves it. Examples are caching and polling server state, cancelling stale requests, date and time handling, and QR codes. Add one when the current task needs it and it replaces code that would be buggy or tedious to maintain. "We might need it later", "it's popular" or a small convenience are not reasons. If a library would help in a later feature, say so and add it in that feature.
- Keep the existing structure and conventions. Do not refactor, reformat or rename unrelated code in the same change.
- Deletion beats addition. Remove dead code instead of commenting it out.
- Be lazy about the solution, never about completeness. Update every caller, test, migration, doc and config your change affects.
- Never cut validation at trust boundaries, error handling that prevents data loss, security controls or tests to make a change smaller.

### Comments

- Code should explain *what* through names and structure. Comment only the non-obvious *why* (a spec rule, a security reason, a workaround), in one line.
- No comments that restate code, no section banners, no commented-out code, no `TODO` without an owner and a reason.
- Javadoc only on cross-system API DTOs and contracts, where the meaning of a field is not obvious.
- If you take a shortcut with a known limit, mark it with `// shortcut: <limit>, <when to upgrade>`.

### Testing

- Every non-trivial change ships with tests in the same change. Money, prices, state transitions, idempotency, concurrency, authentication, authorization and validation always need tests, including the failure and edge paths, not just the happy path.
- A bug fix starts with a test that reproduces the bug.
- Backend tests run on H2 (`MODE=PostgreSQL`, `test` profile) with Flyway migrations applied. Use `@SpringBootTest` with MockMvc for endpoint behavior and plain unit tests for pure logic (price calculation, Luhn checks, signature verification, state machines).
- Tests never call another system or a real external service (PayPal, blockchain, exchange rates). Stub the HTTP client at the boundary.
- Tests must be deterministic. Inject a `java.time.Clock` instead of calling `Instant.now()` in logic that depends on time (expiry, tariffs, payment URL TTL).
- The Bank frontend uses Node's built-in test runner (`npm test`, `node --test`); Parking and PSP frontends currently have no test runner. Run available tests, lint and build for changed frontends.
- `ERROR ... GlobalExceptionHandler : Internal server error` lines in test output are expected. `WebSetupTests` triggers them on purpose.

### Security (this is a payment system)

The spec requires PCI DSS v4.0.1 requirements 3, 4, 7, 8 and 10. [ADR 0014](docs/decisions/0014-pci-dss-scope-per-system.md) says which requirement applies to which system. Cite PCI DSS as the reason for a control only where that ADR puts it in scope, and call everything else hardening. Track controls in `docs/security/pci-dss.md`.

- **Never trust the client.** Amounts, currencies, prices and statuses are computed or verified server-side. The parking system computes the price. The PSP and bank never accept an amount change after a transaction is created. A webhook's amount and currency are checked against the stored order.
- **Authenticate every cross-system call.** Merchant → PSP uses an API key. PSP → bank and webhooks use signatures (HMAC) or certificates. Compare secrets and signatures in constant time (`MessageDigest.isEqual`). Reject requests with stale timestamps, and handle replays idempotently.
- **Card data:** never store CVV/security codes, not even in logs or temporarily in the DB. Store a PAN only in the bank, encrypted, with a separate hash for lookup. Display only the last 4 digits. Card data never passes through the parking system or the PSP.
- **Never log** PANs, CVVs, passwords, API keys, tokens, MFA secrets or full request bodies of payment endpoints.
- **Secrets** come from environment variables. Never commit them. `.env*` files are gitignored, except `.env.development` (non-secret dev defaults) and `*.example`. Only hashes or encrypted values of API keys are stored.
- **Passwords:** use Spring Security's `PasswordEncoder` (BCrypt or Argon2). MFA uses TOTP from an authenticator app such as Google Authenticator (see ADR 0008).
- **Authorization:** check that the caller owns the resource (vehicle, session, order, transaction, account). Never trust IDs from the request alone (prevents IDOR). Deny by default. The parking `SecurityConfig` denies by default. The bank's and PSP's still permit everything, so any endpoint there that touches user or payment data must get proper rules once auth exists.
- **Input validation:** use Bean Validation on every request DTO, with explicit sizes and formats. Use JPA/parameterized queries only and never concatenate SQL or JPQL.
- **Redirects:** success, failed and error URLs come from server-side merchant configuration, never from request parameters (prevents open redirects).
- **Randomness:** use `SecureRandom` or `UUID.randomUUID()` for IDs, tokens, STANs and order IDs.
- **Errors:** never leak stack traces, SQL or internals to clients. Throw the `common/exception` types. Unexpected failures become a generic 500.
- **Audit:** log security-relevant events (logins, failed logins, admin actions, payment status changes, refunds) with actor, action, resource and timestamp, in the system's audit or status-history table.
- CORS lists explicit origins only. Never use `*` together with credentials.

### Payments: correctness rules

- **Money:** use `BigDecimal` (DB `NUMERIC`), always paired with an ISO 4217 currency code. Never `double` or `float`. Round explicitly (`RoundingMode.HALF_UP`, currency scale) at one defined point.
- **Time:** store `Instant` (DB `TIMESTAMP WITH TIME ZONE`) and convert to local time only for display and zone/tariff rules.
- **Status changes:** model them as explicit state machines. Allow transitions only from valid states, record every change (status history/audit), and make terminal states final. The entity owns the transition: one method per event (e.g. `order.acknowledge(...)`, `session.activate(...)`) checks it, sets every field that belongs to the new state and returns the history row, which the service saves in the same transaction. No public status setter or generic `changeStatus`.
- **Idempotency:** every externally triggered operation (transaction init, webhook, refund, bank payment) must be safe to repeat. Enforce it with DB unique constraints (e.g. `(clientId, merchantOrderId)`), not only by checking first.
- **Concurrency:** prevent lost updates with optimistic locking (`@Version`) or conditional updates. Avoid check-then-act races. Concurrent debits of one account must never overdraw it.
- **No DB transaction may stay open across an HTTP call** to another system. Persist intent first, call out, then record the result.
- Every outbound HTTP call has connect/read timeouts and defined behavior when the peer is down or slow. A peer being down must never prevent a system from starting.
- Never activate or extend a parking session until a payment success has been verified.

## Architecture rules

- **Independence:** never share code, modules, databases or tables between the three systems. Keep their scaffolds structurally parallel. If you fix something in shared boilerplate (security config, error handling), fix it in all three.
- **No foreign keys across systems.** Systems refer to each other only through business identifiers (`merchantOrderId`, `pspTransactionId`, `globalTransactionId`, `STAN`). See `docs/decisions/`.
- **API routing:** browser code calls relative `/api/...`. Each Vite dev server proxies `/api` (path unchanged) to its own backend (`API_PROXY_TARGET`). Backend controllers are mapped under `/api`. Browser redirects and payment URLs use published `http://localhost:<port>` URLs, never Docker service names.
- **Backend-to-backend calls** go over the `public-api` Docker network: `http://bank-backend:8081`, `http://parking-backend:8082`, `http://payment-processor-backend:8083`. Make these base URLs configurable with env vars, using these values as defaults.
- **Network isolation:** each DB is on an `internal` `*-data` network, reachable only by its own backend and a `*-db-access` forwarder that publishes `127.0.0.1:543X`. Each frontend shares a `*-web` network only with its own backend.
- **Backend layout:** a package per feature (e.g. `parking/session`, `parking/zone`), plus `common/` and `config/`. Every new feature package splits its classes into layer subpackages, as in the bank:
  - `model/`: entities, enums, value objects.
  - `repository/`: Spring Data repositories.
  - `service/`: services and their internal records.
  - `controller/`: REST controllers.
  - `dto/`: request and response records.
  - Other roles get their own subpackage named for the role (e.g. `client/` for an outbound HTTP client, `job/` for scheduled jobs). Tests mirror the package of the class they test.
  - Older flat packages (parking `auth`, `user`, `audit`, `vehicle`, `zone`) stay as they are. Don't restructure them as part of an unrelated change.
- **Separation of concerns:**
  - **Domain logic in `model/`.** An entity guards its own invariants: valid state transitions, fields that must change together, values that never change after creation. It needs no Spring beans, repositories, clock or current user: pass time and actor in as arguments. Domain logic gets plain unit tests, without Spring.
  - **Orchestration in `service/`.** A service loads and locks entities, decides which domain method to call (rules that span several entities or need a query, e.g. an overlap check), owns transaction boundaries, calls other systems outside transactions, and saves the results.
  - **Controllers** only map HTTP to a service call: DTOs in and out (Java records), never JPA entities, no business logic.
  - New entities inside one system's DB reference each other with `@ManyToOne(fetch = FetchType.LAZY)` (the JPA default is eager), not raw ID fields. Reading only `getId()` on a lazy association runs no query. Use `getReferenceById` when only the foreign key is needed.
- **Lombok** (configured in every backend):
  - DTOs and value objects are Java records, not Lombok classes.
  - Inject dependencies through the constructor with `@RequiredArgsConstructor` and `final` fields. Never use field `@Autowired` in production code.
  - Log with `@Slf4j`.
  - JPA entities use `@Getter` and `@NoArgsConstructor(access = AccessLevel.PROTECTED)`. `@Setter` only on freely editable fields (e.g. a name). Fields with rules (status, amounts, external IDs) change only through domain methods. Never `@Data`, `@EqualsAndHashCode` or `@ToString` on entities: they trigger lazy loading and break `Set`s and Hibernate identity. If an entity needs equality, base it on the ID only.
  - Exclude secrets, PAN data and hashes from any generated `toString` with `@ToString.Exclude`, or don't generate one. Never use `@Builder` or `@AllArgsConstructor` on entities.
- **Errors:** throw `NotFoundException` (404), `BadRequestException` (400) or `InternalServerErrorException` (500) from `common/exception`. `GlobalExceptionHandler` returns `ErrorResponse` JSON `{code, message, errors}`. Add a new exception type only when a new HTTP status is needed (e.g. 401, 403, 409).
- **Database:** Flyway owns the schema (`src/main/resources/db/migration`), with `spring.jpa.hibernate.ddl-auto=validate`.
  - `V1__init.sql` is intentionally empty. Add changes as new `V<n>__<description>.sql` files.
  - **Never edit a migration that has been merged.** Add a new one instead.
  - SQL must work on both PostgreSQL and H2 in PostgreSQL mode.
  - Enforce invariants in the schema (`NOT NULL`, `UNIQUE`, `CHECK`, FKs within the same DB).
  - Dev credentials are `postgres/postgres`. Override them with `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`.
- **Health:** `/actuator/health` (includes the DB) is used by Compose health checks. Do not break it.

## Documentation

Docs are part of the change and are reviewed with the code. See `docs/README.md` for the full guide.

- Made or changed a design decision → add an ADR in `docs/decisions/`.
- Added or changed a cross-system API → update the contract in `docs/api/` in the same PR. Both sides implement against it.
- Started or finished a feature → create or update its doc in `docs/features/`.
- Implemented a security control → update `docs/security/pci-dss.md`.
- Hit an unresolved question → add it to `docs/open-questions.md`. When it is resolved, remove it and link the ADR.
- Changed commands, ports or setup → update this file and `README.md`.

## Commands

Everything runs through Docker Compose (`docker-compose.yaml`), so a host JDK or Node is not required. Run commands from the repo root. Service names follow the pattern `<system>-{db,db-access,backend,frontend}`, where system is `bank`, `parking` or `payment-processor`.

Starting the PSP backend requires `PSP_OUTBOX_KEY`, a stable Base64-encoded random 32-byte key used to encrypt temporary invitation passwords. Generate it once with `openssl rand -base64 32`, store it in the local environment or a secret manager, and never commit it. Configuring PayPal also requires a separate stable 32-byte `PSP_PAYMENT_METHOD_CONFIG_KEY` for encrypted merchant credentials. PayPal API calls use the sandbox base URL by default; set `PSP_PAYPAL_API_BASE_URL=https://api-m.paypal.com` for production and set `PSP_FRONTEND_BASE_URL` to the publicly reachable PSP frontend origin. PSP invitation email uses Gmail SMTP at `smtp.gmail.com:587` with STARTTLS; set `PSP_SMTP_USERNAME` and `PSP_SMTP_PASSWORD` in a local `.env` file (see `.env.example`). Use a Google App Password, never the account password, and never commit it.

### Stack

```sh
docker compose --profile all up --build --wait          # whole stack (~30 s when cached)
docker compose --profile parking up --build --wait      # one system: bank | parking | payment-processor
docker compose up -d --wait parking-db                  # one DB (+ its localhost forwarder) only
docker compose ps
docker compose logs -f parking-backend parking-frontend
docker compose logs --tail 100 parking-backend
docker compose --profile parking stop                   # stop one system, keep data
docker compose --profile all down                       # stop everything; DB volumes persist
docker compose --profile all down -v                    # also DELETE all DB data, Maven caches and node_modules volumes
```

Health checks: `curl -s localhost:8082/actuator/health` (directly) or `curl -s localhost:5172/api/actuator/health` (through the Vite proxy).

### Backend

There is no hot reload. After Java or resource changes:

```sh
docker compose restart parking-backend && docker compose up -d --wait parking-backend   # restart doesn't wait for health
```

After changing `pom.xml` or the Dockerfile, rebuild with `docker compose --profile parking up --build --wait`.

Tests (H2, no DB needed, so they also work while the stack is down):

```sh
docker compose run --rm --no-deps parking-backend mvn -B test
docker compose run --rm --no-deps parking-backend mvn -B test -Dtest=WebSetupTests
docker compose run --rm --no-deps parking-backend mvn -B test -Dtest='WebSetupTests#mapsCustomClientErrors'
```

Add `-q` to see only failures. Reports are in `target/surefire-reports/`. Use `bank-backend` or `payment-processor-backend` for the other systems.

### Frontend

`src`, `public` and config files hot-reload. Restart the frontend container after changing `package-lock.json`, so it reruns `npm ci`. Add or upgrade a dependency on the host (`npm install <pkg>` in the frontend dir) so `package-lock.json` is updated, then restart.

```sh
docker compose exec bank-frontend npm test
docker compose exec bank-frontend npm run lint
docker compose exec bank-frontend npm run build
docker compose exec parking-frontend npm run lint       # frontend container must be running
docker compose exec parking-frontend npm run build
docker compose exec payment-processor-frontend npm run lint
docker compose exec payment-processor-frontend npm run build
docker compose restart parking-frontend
```

### Bank mobile (outside Docker)

Use Node 24 and Expo Go for SDK 58. From `bank/mobile`:

```sh
npm ci
npm start                 # Expo Go, port 8084 (bank backend uses 8081)
npm run android           # Android development target
npm run ios               # iOS development target
npm test                  # pure service tests, no network
npm run lint
npm run typecheck         # start Expo once to generate route types
npm run build             # iOS + Android JS/assets export, not APK/IPA
```

The app supports only iOS and Android and uses real customer/IPS services configured through API/web URLs; see `docs/features/bank-mobile.md`. Keep credentials/tokens out of route params and logs. Tokens use SecureStore on both platforms. Do not cite mock MFA as an implemented PCI control. No DI framework or global-state dependency is needed.

### Database commands

```sh
docker compose exec parking-db psql -U postgres -d parking_system      # DBs: bank | parking_system | payment_processor
docker compose exec parking-db psql -U postgres -d parking_system -c 'select version, description, success from flyway_schema_history;'
psql -h 127.0.0.1 -p 5432 -U postgres parking_system                    # from host / IDE, password postgres (5431 bank, 5433 PSP)
```

To reset one system's DB during development, drop its volume and start it again: `docker compose --profile parking down`, then `docker volume rm parking-system_parking-db-data`.

### On the host (optional; needs Java 21 / Node 24)

```sh
cd parking_system/backend && ./mvnw test                     # or: ./mvnw spring-boot:run (needs the DB: docker compose up -d --wait parking-db)
cd parking_system/frontend && npm ci && npm run lint && npm run build   # or: npm run dev
cd bank/frontend && npm ci && npm test && npm run lint && npm run build
```

### Before you say a change is done

Run the following for every system you touched:

1. Backend: `docker compose run --rm --no-deps <system>-backend mvn -B test` passes.
2. Frontend: available tests pass, and `npm run lint` and `npm run build` pass.
3. If you changed runtime config, Compose, migrations or cross-system calls: `docker compose --profile all up --build --wait` succeeds.

## Git

- Don't commit or push unless asked. Branch off `main` and use focused commits with imperative messages (e.g. `Add parking zone tariffs`).
- Never commit secrets, `.env` files, `target/`, `node_modules/`, `dist/`, IDE folders or generated archives.
