# Miroir Backend (Java / Spring Boot)

Backend service for **MIROIR**, a fashion e-commerce and AI styling platform featuring multi-shop catalog management, transactional checkout, PayOS billing/subscriptions, returns/disputes, virtual try-on, and multimodal RAG outfit recommendations.

Built with **Java 21**, **Spring Boot 4.2**, **MongoDB**, **Redis**, **Redisson**, **Resilience4j**, and **Nginx** as a five-module DDD modular monolith.

---

## Runtime Architecture

```text
React Frontend (frontend-java :5175)
        │
        ▼
  Nginx Gateway (:5003)  ── per-IP rate limits, passive failover, /actuator blocked
   ├── api-1 (:5101)  ──┐
   └── api-2 (:5102)  ──┼── MongoDB Atlas (Transactions + Vector Search)
                        ├── Catalog Redis (:6380, 64 MB allkeys-lru) ── payload, generation, Redisson RLock
  worker-1 (:5103)   ───┼── Auth Redis    (:6381, 64 MB noeviction)  ── login & OTP token buckets
                        └── Prometheus + Grafana (:3000)             ── API, JVM, MongoDB, AI circuits
```

- **Two API instances (`WORKERS_ENABLED=false`)** serve stateless HTTP traffic behind Nginx round-robin with no sticky sessions.
- **One dedicated worker (`WORKERS_ENABLED=true`)** executes scheduled background workflows (`catalog-cache-outbox`, `catalog-ai`, `product-image-ai`, `expire-orders`, `billing`, `account-media-deletions`, `strategy-reports`) and blocks `/api/*`.
- **Chat / Socket.IO** is intentionally disabled across gateway, backend (`CHAT_ENABLED=false`, `SOCKET_ENABLED=false`), and `frontend-java` in the current multi-instance topology.

---

## Module Structure

Dependency direction: `controller → application → domain`; `infrastructure` implements domain repositories and application ports; `start` wires configuration, indexes, and worker schedules.

| Module | Responsibility |
| --- | --- |
| `miroir-domain` | Pure Java aggregates, value objects, domain policies, and repository contracts (`Order`, `Cart`, `Product`, `Shop`, `Account`, `ReturnRequest`, `Dispute`, `Billing*`, `Styling`, `Shipping`). Zero Spring/Mongo/HTTP dependencies. |
| `miroir-application` | Typed commands, queries, application ports, and `@Transactional` use cases orchestrated by domain `*Support` facades. |
| `miroir-infrastructure` | Spring Data MongoDB (`MongoTemplate`, `MongoTransactionManager`, transaction retry advisors), Redis catalog cache + Redisson `RLock` + transactional outbox, Redis auth rate limiter, Resilience4j AI circuit breakers, PayOS SDK, Gemini/Groq, PiAPI/Genlook, GHN/GHTK, Cloudinary, Resend, and Apache POI Excel adapters. |
| `miroir-controller` | 32 REST controllers, stateless Spring Security JWT filter chain (`@PreAuthorize`, `@AuthenticationPrincipal`), direct command binding, standardized `ResultMessage<T>` envelopes, and centralized `@RestControllerAdvice` error handling. |
| `miroir-start` | Application entrypoint (`--seed-admin` CLI support), Spring configuration classes, MongoDB index bootstrap, and `WorkerSchedule`. |

---

## Key Engineering Highlights

### 1. Security, API Contracts & Two-Layer Auth Throttling
- **Stateless Spring Security:** Bearer JWT authentication (`USER`, `SHOP_OWNER`, `ADMIN`) verifying live account status per request; resource ownership and subscription eligibility enforced in application workflows. Actuator Prometheus metrics are isolated behind a separate constant-time bearer token (`MIROIR_METRICS_TOKEN`). See [SPRING_SECURITY.md](docs/SPRING_SECURITY.md).
- **Standardized Contracts:** Unified `{ success, message, code, result }` JSON envelope via `ResultMessage<T>` and `GlobalExceptionHandler`; strict response DTO mapping (`FAIL_ON_UNKNOWN_PROPERTIES`) and null-means-unchanged update semantics. See [TYPED_API_RESULTS.md](docs/TYPED_API_RESULTS.md) and [NULL_UPDATE_CONTRACT.md](docs/NULL_UPDATE_CONTRACT.md).
- **Two-Layer Auth Rate Limiting:** Nginx per-IP throttling (`limit_req`) combined with atomic Redis token buckets on an isolated `noeviction` Redis (`:6381`) using HMAC-hashed subject keys and fail-closed `503` behavior. See [AUTH_RATE_LIMIT.md](docs/AUTH_RATE_LIMIT.md).

### 2. Transactional Checkout, Inventory & Billing
- **Atomic Checkout & Idempotency:** Multi-shop checkout executes inside native MongoDB transactions (`@Transactional("mongoTransactionManager")`) with conditional variant stock updates (`stockQuantity >= qty`) and persistent idempotency keys (`checkout_batches`), never trusting cached catalog prices or stock.
- **Safe Transaction Retries:** Full transaction retries run only on `TransientTransactionError`, while `UnknownTransactionCommitResult` retries commit only (`RetryingMongoTransactionManager`).
- **Billing & Lifecycle Workers:** Monthly subscription plans with proration/credit, PayOS webhook verification + active status sync, postpaid commission/try-on overage ledgers, invoice overdue suspension, and automated order expiration/restock.

### 3. Distributed Catalog Caching, SWR & Transactional Outbox
- **Shared Redis Cache (`v4`):** Caches public catalog projections (`products`, `products/{id}`, `shops/{id}`, `outfits`) with per-JVM **Caffeine** hot-product admission (`>= 3` views / 60s, max 10,000 IDs/JVM), **Redisson `RLock`** stampede protection, and **stale-while-revalidate** (30–33s soft TTL, +60s stale window, bounded background refresh pool). Cold-cache lock timeouts or Redis outages fail closed with retryable `HTTP 503` + `Retry-After: 1` to protect MongoDB. See [REDIS_CACHE_LOCK.md](docs/REDIS_CACHE_LOCK.md) and [HOT_PRODUCT_CACHE.md](docs/HOT_PRODUCT_CACHE.md).
- **Transactional Outbox Invalidation:** Fast-path MongoDB driver commit listeners are paired with a durable `catalog_cache_outbox` collection written atomically in the same MongoDB transaction across product, inventory, order, shop, subscription, and review writes. The worker claims batches atomically (`workerToken` + 60s lease fencing), coalesces up to 100 events into a single Redis generation UUID rotation, backs off exponentially (`2s..60s`) on Redis errors, and relies on a 7-day TTL index on `completedAt` for automatic retention. See [CATALOG_CACHE_OUTBOX.md](docs/CATALOG_CACHE_OUTBOX.md).

### 4. Multimodal AI Pipeline, Hybrid RAG & Resilience
- **Product-Image AI & Hybrid Stylist RAG:** Saving a product image enqueues durable MongoDB jobs (`product_image_jobs`) with lease/version fencing. The worker downloads and normalizes images safely (HTTPS host allowlist, size/pixel caps), runs structured attribute analysis (`gemini-3.5-flash-lite`) for selective merchant approval, and generates native 768-dim image embeddings (`gemini-embedding-2`). The AI stylist fuses Atlas Vector Search text and image candidates via **Reciprocal Rank Fusion (RRF)**, applies user-memory reranking and product-ID grounding validation, and preserves shop/plan/stock filters. See [PRODUCT_IMAGE_AI.md](docs/PRODUCT_IMAGE_AI.md).
- **Resilience4j AI Circuit Breakers:** Six isolated per-process circuit breakers (`gemini_generation`, `gemini_embedding`, `gemini_image_analysis`, `gemini_image_embedding`, `piapi_create`, `piapi_status`) record HTTP 408/5xx/slow calls (ignoring 4xx/429), protect outbound provider calls, preserve pending async try-on semantics, and export Micrometer/Grafana metrics. See [AI_CIRCUIT_BREAKERS.md](docs/AI_CIRCUIT_BREAKERS.md).

---

## Quick Start

### Prerequisites
- **JDK 21** (Maven Wrapper `mvnw` / `mvnw.cmd` included)
- **MongoDB** replica set or MongoDB Atlas (transactions required)
- **Docker** (optional — required for Redis, Nginx gateway, and Prometheus/Grafana stack)

### Standalone Local Run

```powershell
Copy-Item .env.example .env
# Configure MONGODB_URI, MONGODB_DB_NAME, JWT_SECRET, and optional provider keys in .env

./run.ps1 Build
./run.ps1 Run
```

Default standalone API runs at `http://localhost:5001/api`.

Seed or update an admin account explicitly (not auto-seeded at startup):

```powershell
$env:ADMIN_EMAIL='admin@example.test'
$env:ADMIN_PASSWORD='your-secure-password'
./run.ps1 SeedAdmin
```

### Distributed Local Topology (Nginx + 2 APIs + 1 Worker + 2 Redis)

```powershell
./mvnw.cmd -B package -DskipTests
./tools/start-distributed.ps1 -DockerApi

# Stop the local cluster
./tools/stop-distributed.ps1
```

See [DISTRIBUTED_DEPLOYMENT.md](docs/DISTRIBUTED_DEPLOYMENT.md) and [monitoring/README.md](monitoring/README.md) for full cluster, Redis, and Prometheus/Grafana instructions.

---

## Testing & Verification

Run the architecture boundary checks and full Maven verification suite:

```powershell
# Verify DDD module dependency & controller boundary rules
./tools/verify-architecture.ps1

# Run unit tests (Mongo/Redis integration tests skip when local URI is unset)
./run.ps1 Verify

# Run full suite including MongoDB replica-set integration tests
$env:MIROIR_TEST_MONGO_URI='mongodb://127.0.0.1:27029/?directConnection=true'
./run.ps1 Verify
```

- Integration tests enforce localhost-only MongoDB URIs, create isolated UUID databases, and clean them up automatically.
- Catalog k6 load tests are documented separately in [load-tests/catalog/README.md](load-tests/catalog/README.md).

---

## Architecture & Operations Docs

- [Distributed Deployment (Nginx + 2 APIs + Worker)](docs/DISTRIBUTED_DEPLOYMENT.md)
- [Catalog Cache, Redisson Lock & SWR](docs/REDIS_CACHE_LOCK.md)
- [Transactional Outbox for Catalog Invalidation](docs/CATALOG_CACHE_OUTBOX.md)
- [Auth Rate Limiting (Nginx + Redis)](docs/AUTH_RATE_LIMIT.md)
- [Spring Security Architecture](docs/SPRING_SECURITY.md)
- [Resilience4j AI Circuit Breakers](docs/AI_CIRCUIT_BREAKERS.md)
- [Product-Image AI & Multimodal Retrieval](docs/PRODUCT_IMAGE_AI.md)
- [Typed API Results & Error Handling](docs/TYPED_API_RESULTS.md)
- [Monitoring (Prometheus & Grafana)](monitoring/README.md)
