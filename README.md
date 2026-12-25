# UPay Bank — Distributed Core Banking Service (CBS)

UPay Bank is a microservice-based Core Banking Service built with **Java 21**, **Spring Boot 3.5.5**, **MySQL 8**, and **Apache Kafka**. It demonstrates production-grade financial engineering patterns including the **Transactional Outbox Pattern**, **Event-Driven SAGA with Failure Compensation**, **Multi-Layer Idempotency**, **Deadlock-Free Pessimistic Row Locking**, and **Dead-Letter Queues (DLQ)**.

---

## System Architecture

```mermaid
flowchart LR
    Client([Client / React UI / Ops Portal]) --> GW[apiGateway :8080<br/>WebFlux · JWT Auth · Routing]

    GW -->|Non-Blocking REST<br/>WebClient| US[userService :8081<br/>Auth & KYC Profiles]
    GW -->|Reverse Proxy REST| AS[accountService :8082<br/>Balances & Row Locking]
    GW -->|Reverse Proxy REST| LS[ledgerService :8083<br/>Ledger & SAGA Coordinator]

    US --- DB1[(user_service_db)]
    AS --- DB2[(account_service_db<br/>+ Outbox)]
    LS --- DB3[(ledger_service_db<br/>+ Outbox)]

    LS -->|Topic: ledger.transaction.created| K[[Apache Kafka]]
    K -->|Consume| AS
    AS -->|Topic: account.transaction.status| K
    K -->|Consume| LS
    K -.->|After 3 Retries| DLQ[[*.dlq Topics]]
```

## Inter-Service Communication Model

| Flow | Pattern | Protocol | Why |
| :--- | :--- | :--- | :--- |
| Client $\rightarrow$ `apiGateway` $\rightarrow$ Services (`/api/**`) | Synchronous Reverse Proxy | HTTP/REST | Low-latency reads, JWT validation, and `X-User-Id` header injection. |
| `apiGateway` (`AuthController`) $\rightarrow$ `userService` | Synchronous Non-Blocking | HTTP/REST (`WebClient`) | Immediate credential validation and JWT issuance on login/register. |
| `ledgerService` $\rightarrow$ `accountService` | Asynchronous Event-Driven | Kafka + Outbox (`ledger.transaction.created`) | Decouples transaction intake from balance mutations; survives downstream outages. |
| `accountService` $\rightarrow$ `ledgerService` | Asynchronous SAGA Callback | Kafka + Outbox (`account.transaction.status`) | Finalizes ledger entries (`PROCESSED`) or records failure/rollback (`FAILED` + reason). |

---

## End-to-End SAGA Transfer Flow

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant GW as apiGateway
    participant LS as ledgerService
    participant K as Kafka
    participant AS as accountService

    C->>GW: POST /api/ledger/transactions (Bearer JWT + Idempotency-Key)
    GW->>LS: Forward with verified X-User-Id
    LS->>LS: @Transactional: Check Idempotency + Save LedgerEntry (PENDING) + Save Outbox
    LS-->>C: 202 Accepted { txnId, status: PENDING }

    LS->>K: OutboxPublisher polls (SKIP LOCKED) -> ledger.transaction.created
    K->>AS: KafkaConsumerService consumes event
    AS->>AS: @Transactional: Check AccountIdempotency + Lock rows in sorted order (FOR UPDATE)
    alt Valid & Sufficient Funds
        AS->>AS: Update Balances + Save Outbox (SUCCESS)
    else Insufficient Funds / Validation Error
        AS->>AS: Reject Balance Mutation + Save Outbox (FAILURE + reason)
    end

    AS->>K: OutboxService polls -> account.transaction.status
    K->>LS: AccountStatusConsumer updates LedgerEntry (PROCESSED or FAILED)
```

---

## Microservices & Codebase Map

### 1. `apiGateway` (Port `8080`)
Entry point handling JWT issuance, Bearer token validation, header sanitization, and non-blocking routing.
* `ApiGatewayApplication.java` — Spring Boot reactive application entry point.
* `config/GatewayRoutesConfig.java` — Declarative routes mapping `/api/users/**`, `/api/accounts/**`, and `/api/ledger/**` to downstream services.
* `config/SecurityConfig.java` — Disables CSRF/basic auth so custom JWT `GlobalFilter` controls API access.
* `config/WebClientConfig.java` — Provides non-blocking `WebClient` targeting `userService`.
* `controller/AuthController.java` — Public `/auth/register` and `/auth/login` endpoints minting HS256 JWTs.
* `jwt/JwtUtil.java` — Generates and verifies signed JWTs containing `userId` (`sub`) and `username`.
* `jwt/JwtAuthenticationFilter.java` — GlobalFilter validating Bearer tokens on `/api/**` and injecting `X-User-Id`.
* `model/{AuthRequest,AuthResponse,RegisterRequest}.java` — Request/response DTOs for authentication.

### 2. `userService` (Port `8081` | DB: `user_service_db`)
Manages user credentials, BCrypt hashing, and KYC profile state.
* `UserServiceApplication.java` — Service entry point.
* `config/SecurityConfig.java` — Configures `BCryptPasswordEncoder` and permits gateway-forwarded HTTP requests.
* `controller/UserController.java` — Exposes `/internal/users/**` (gateway auth) and `/api/users/me` (profile lookup).
* `service/UserService.java` — Handles unique registration, password verification, and DTO conversion.
* `entity/User.java` — JPA entity mapped to `users` (`char(36)` UUID PK, `kyc_status`).
* `repository/UserRepository.java` — Queries users by username/email/UUID.
* `dto/UserDto.java` — Safe profile projection excluding password hashes.
* `exception/GlobalExceptionHandler.java` — Maps domain errors to structured `400 Bad Request` JSON responses.

### 3. `ledgerService` (Port `8083` | DB: `ledger_service_db`)
Immutable transaction record and SAGA coordinator initiating debits, credits, and transfers.
* `LedgerServiceApplication.java` — Service entry point with `@EnableScheduling` for outbox polling.
* `controller/LedgerController.java` — Exposes `POST /api/ledger/transactions` (`202 Accepted`) and transaction status lookups.
* `service/LedgerService.java` — Validates requests, enforces ingress `Idempotency-Key`, and atomically writes `LedgerEntry` + `OutboxEvent`.
* `service/OutboxPublisher.java` — Scheduled poller (`FOR UPDATE SKIP LOCKED`) publishing pending events to `ledger.transaction.created` with retry/DLQ tracking.
* `service/AccountStatusConsumer.java` — Kafka listener consuming `account.transaction.status` to transition ledger rows to `PROCESSED` or `FAILED`.
* `service/OutboxService.java` — Helper wrapper for transactional outbox persistence.
* `config/{KafkaProducerConfig,KafkaConsumerConfig}.java` — Idempotent Kafka producer (`acks=all`) and consumer with 3-retry backoff $\rightarrow$ `.dlq`.
* `entity/{LedgerEntry,OutboxEvent,IdempotencyKey}.java` — Entities for `ledger_entries`, `outbox`, and `ledger_idempotency`.
* `repository/{LedgerEntryRepository,OutboxRepository,IdempotencyRepository}.java` — Spring Data JPA + native `SKIP LOCKED` queries.
* `dto/{TransactionRequest,TransactionResponse,AccountStatusMessage}.java` — API and Kafka event contracts.

### 4. `accountService` (Port `8082` | DB: `account_service_db`)
Owns mutable account balances, row-level concurrency locking, and event-driven balance execution.
* `AccountServiceApplication.java` — Service entry point with `@EnableScheduling`.
* `controller/AccountController.java` — Exposes `POST /api/accounts` (account provisioning) and `GET /api/accounts/me` (balance lookup).
* `service/AccountService.java` — Creates `UPAY`-prefixed accounts and serves balance queries.
* `service/KafkaConsumerService.java` — Consumes `ledger.transaction.created`, enforces `AccountIdempotency`, locks accounts in deterministic sorted order (`FOR UPDATE`), applies debit/credit/transfer math, and writes `TRANSACTION_RESULT` to `outbox`.
* `service/OutboxService.java` & `service/ProducerService.java` — Polls `outbox` and publishes results synchronously to `account.transaction.status`.
* `config/KafkaConfig.java` — Configures Kafka producer, consumer, retry backoff, and `ledger.transaction.created.dlq`.
* `entity/{Account,AccountIdempotency,OutboxEvent}.java` — Entities with `@Version` optimistic lock and `reserved` fund column.
* `repository/{AccountRepository,AccountIdempotencyRepository,OutboxRepository}.java` — Includes `@Lock(PESSIMISTIC_WRITE)` queries.
* `dto/{CreateAccountRequest,AccountResponse,LedgerTransactionEvent,TransactionResultEvent}.java` — API & Kafka DTOs.
* `util/JsonUtil.java` — Jackson serialization helper.

---

## Container Inventory (Docker Compose)

Running `docker compose up -d --build` from the root directory spins up **8 containers** connected over a private bridge network (`upay-net`):

| Container Name | Image | Role & Responsibility |
| :--- | :--- | :--- |
| `upay-mysql` | `mysql:8.0` | Hosts the 3 isolated databases (`user_service_db`, `account_service_db`, `ledger_service_db`). Runs `docker/mysql/init.sql` on first boot. Exposed on host port `3307` to avoid clashing with local MySQL on `3306`. |
| `upay-kafka` | `apache/kafka:3.9.0` | Single-node Apache Kafka broker running in **KRaft mode** (no ZooKeeper needed). Handles async SAGA events and DLQ topics. Internal port `9092`, host-accessible port `29092`. |
| `upay-kafka-init` | `apache/kafka:3.9.0` | **One-shot init container.** Waits for Kafka to be healthy, creates the 4 required topics (`ledger.transaction.created`, `account.transaction.status`, and their `.dlq` counterparts) with 3 partitions each, and exits (`Exited (0)` is expected). |
| `upay-kafka-ui` | `provectuslabs/kafka-ui` | Web dashboard on `http://localhost:8090` to inspect Kafka topics, consumer group lag, live SAGA payloads, and DLQ messages. |
| `upay-user-service` | `upay/user-service:latest` | Manages user registration, BCrypt password verification, and KYC profiles (`:8081`). |
| `upay-account-service` | `upay/account-service:latest` | Owns account creation, balances, `FOR UPDATE` row locking, and consumes `ledger.transaction.created` (`:8082`). |
| `upay-ledger-service` | `upay/ledger-service:latest` | Records immutable ledger entries, enforces `Idempotency-Key`, polls `outbox` to Kafka, and consumes `account.transaction.status` (`:8083`). |
| `upay-api-gateway` | `upay/api-gateway:latest` | Reactive WebFlux entry point (`:8080`). Handles `/auth/*` login/register, validates JWTs on `/api/**`, injects `X-User-Id`, and routes traffic to downstream services. |

---

## Deployment Architecture Diagrams

### 1. Docker Compose Topology (`docker-compose.yml`)

All containers communicate inside the `upay-net` bridge network using their **Docker service names** as hostnames.

```mermaid
flowchart LR
    Client([Client / Smoke Test]) --> GW

    subgraph NET["Docker Network: upay-net"]
        GW["upay-api-gateway<br/> Host: 8080"]
        US["upay-user-service<br/> Host: 8081"]
        AS["upay-account-service<br/> Host: 8082"]
        LS["upay-ledger-service<br/> Host: 8083"]

        DB[("upay-mysql<br/> Host: 3307")]
        K[["upay-kafka (KRaft)<br/> Host: 29092"]]
        KINIT["upay-kafka-init<br/>(One-Shot Topic Creator)"]
        KUI["upay-kafka-ui<br/> Host: 8090"]

        GW --> US
        GW --> AS
        GW --> LS

        US --> DB
        AS --> DB
        LS --> DB

        LS <--> K
        AS <--> K
        KINIT -.-> K
        KUI -.-> K
    end
```

### 2. Local Kubernetes Single-Pod Topology (`k8s/upay-pod.yaml`)

For lightweight local testing inside a single Kubernetes Pod, all containers share one `localhost` network namespace.

```mermaid
flowchart LR
    HOST([Laptop / smoke-test.ps1]) --> SVC["K8s Service:<br/> upay-cbs-gateway<br/> Target: 8080"]
    SVC --> GW

    subgraph POD["Pod: upay-cbs-pod (Shared localhost Network)"]
        GW["api-gateway<br/>Port: 8080"]
        US["user-service<br/>Port: 8081"]
        AS["account-service<br/>Port: 8082"]
        LS["ledger-service<br/>Port: 8083"]
        DB[("mysql<br/>Port: 3306")]
        K[["kafka (KRaft)<br/>Port: 29092"]]

        GW --> US
        GW --> AS
        GW --> LS

        US --> DB
        AS --> DB
        LS --> DB

        LS <--> K
        AS <--> K
    end

    CM[("ConfigMap: upay-mysql-init<br/>(init.sql)")] -.-> DB
```

---

## Quickstart: Running & Testing

### Option A: Docker Compose (Recommended for Local Dev)

Always run Compose commands from the **root** `UPay_Bank` directory (where `docker-compose.yml` lives):

```powershell
# 1. Build all 4 Java 21 images and start the full stack
docker compose up -d --build

# 2. Verify all containers are healthy (upay-kafka-init should show Exited 0)
docker compose ps

# 3. Run the automated end-to-end API & SAGA smoke test
.\scripts\smoke-test.ps1

# 4. Inspect Kafka topics & SAGA messages in your browser
#    http://localhost:8090
```

**Teardown:**
```powershell
# Stop containers (keeps MySQL data)
docker compose down

# Stop containers AND wipe volumes (fresh DB init on next boot)
docker compose down -v
```

### Option B: Local Kubernetes Pod (Docker Desktop K8s / Minikube / Kind)

```powershell
# 1. Build the local Docker images first
docker compose build

# 2. Create the MySQL init.sql ConfigMap and deploy the Pod + Service
kubectl create configmap upay-mysql-init --from-file=init.sql=docker/mysql/init.sql
kubectl apply -f k8s/upay-pod.yaml

# 3. Wait until READY shows 6/6, then forward port 8080
kubectl get pods -w
kubectl port-forward pod/upay-cbs-pod 8080:8080

# 4. Run the smoke test against the Pod
.\scripts\smoke-test.ps1
```

> **Want to see how this scales to Production Kubernetes?** See [`Prod_K8s.md`](./Prod_K8s.md) for a complete, beginner-friendly guide covering separate `Deployment`s, `StatefulSet`s, Persistent Storage (`PVC`), `ConfigMap`/`Secret`, and Kubernetes Networking (`Service` & `Ingress`).

## Roadmap Status
* [x] Phase 1: JDK 21 Migration, Kafka/Outbox Contract Alignment, Row Locking & Idempotency
* [x] Phase 2: Docker Compose, MySQL `init.sql`, & Kubernetes/Podman Pod Manifests
* [ ] Phase 3: Unit Test Suite (JUnit 5 + Mockito + JaCoCo)
* [ ] Phase 4: Redis Edge Rate Limiting & Caching
* [ ] Phase 5: Observability (OpenTelemetry + Jaeger + ELK)
* [ ] Phase 6: React Banking UI & Operations (Ops) Portal