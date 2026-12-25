# Production Kubernetes (K8s) Guide — Using UPay Bank as a Blueprint

This guide teaches Kubernetes from the ground up using **UPay Bank** as a real-world example. If you have never worked with Kubernetes before, read this top-to-bottom—by the end, you will understand **why** every YAML file exists, **how** Kubernetes networking actually works, and **how** to deploy any microservice architecture to production.

---

## 1. Why Our Local Single-Pod Setup Is NOT Production-Ready

In our local `k8s/upay-pod.yaml`, we packed all 6 containers (MySQL, Kafka, and 4 Spring Boot apps) into **one single Pod**. That is great for learning and quick local tests, but in production it breaks every rule of resilience:

1. **No Independent Scaling:** If `account-service` is overwhelmed with transfers, you cannot scale just `account-service` to 3 replicas without also duplicating MySQL, Kafka, and `user-service`.
2. **Single Point of Failure:** If the server (Node) running that Pod crashes, the entire bank goes offline.
3. **No Self-Healing:** A raw `Pod` is not recreated if it gets deleted or evicted.
4. **Ephemeral Storage:** If the MySQL container restarts inside a plain Pod without a Persistent Volume, **all bank balances are wiped**.

In **Production Kubernetes**, every microservice gets its own independent **Deployment**, databases/brokers get **StatefulSets + Persistent Volumes**, and all traffic flows through **Services** and an **Ingress**.

---

## 2. Core Kubernetes Building Blocks (Zero-to-One Mental Model)

Think of Kubernetes as an **operating system for a cluster of servers (Nodes)**:

| K8s Object | Plain-English Analogy | Used in UPay Bank For |
| :--- | :--- | :--- |
| **Namespace** | A virtual folder/environment (`upay-prod`, `upay-dev`) that isolates resources. | Grouping all UPay Bank resources cleanly. |
| **Pod** | The smallest unit—a wrapper around 1 container (occasionally 2 with a sidecar). Has its own temporary IP address. | Running one instance of `ledger-service`. |
| **Deployment** | A **manager** for stateless Pods. You tell it *"always keep 2 replicas of `account-service` running"*, and it self-heals crashes and handles zero-downtime rolling updates. | `api-gateway`, `user-service`, `account-service`, `ledger-service`. |
| **StatefulSet** | Like a Deployment, but for **stateful** apps that need a **stable network name** (`mysql-0`) and a **dedicated hard drive** that survives restarts. | `mysql`, `kafka`. |
| **PersistentVolumeClaim (PVC)** | A request for durable cloud disk storage (e.g., AWS EBS / GCP Persistent Disk) that outlives the Pod. | Storing MySQL tables (`/var/lib/mysql`) and Kafka logs. |
| **ConfigMap** | A key-value dictionary for **non-sensitive** configuration (URLs, ports, `init.sql`). | Service URLs, Kafka bootstrap server, `init.sql`. |
| **Secret** | Like a ConfigMap, but for **sensitive** data (passwords, JWT signing keys). | `DB_PASSWORD`, `JWT_SECRET`. |
| **Service** | A **permanent internal phone number (DNS name + static IP)** and load balancer in front of temporary Pods. | Letting `api-gateway` call `http://user-service:8081` reliably. |
| **Ingress** | The **front door / reverse proxy** (NGINX, AWS ALB) that routes external HTTPS traffic (`https://api.upaybank.com`) into your cluster. | Exposing `api-gateway` to the public internet securely. |

---

## 3. Production Architecture Diagram

```mermaid
flowchart TB
    Internet --> ING["Ingress Controller<br/> (HTTPS :443)<br/>api.upaybank.com"]
    ING --> GW_SVC

    subgraph NS["Namespace: upay-prod"]
        subgraph EDGE["Edge Layer"]
            GW_SVC["Src: api-gateway<br/>Type: ClusterIP<br/> Port: 8080"]
            GW_P1["Pod: api-gateway-1<br/>Port: 8080"]
            GW_P2["Pod: api-gateway-2<br/>Port: 8080"]
            GW_SVC --> GW_P1 & GW_P2
        end

        subgraph APPS["Stateless Microservices (Deployments)"]
            US_SVC["Src: user-service<br/>ClusterIP<br/> Port: 8081"]
            US_P["Depl: user-service<br/>(2 Replicas)"]
            US_SVC --> US_P

            AS_SVC["Src: account-service<br/>ClusterIP<br/> Port: 8082"]
            AS_P["Depl: account-service<br/>(3 Replicas)"]
            AS_SVC --> AS_P

            LS_SVC["Src: ledger-service<br/>ClusterIP<br/> Port: 8083"]
            LS_P["Depl: ledger-service<br/>(2 Replicas)"]
            LS_SVC --> LS_P
        end

        subgraph DATA["Stateful Data Layer (StatefulSets + PVCs)"]
            DB_SVC["Service: mysql<br/>ClusterIP (Headless)<br/> Port: 3306"]
            DB_STS["StatefulSet: mysql-0<br/>Port: 3306"]
            DB_PVC[("PVC: mysql-data<br/>20Gi SSD")]
            DB_SVC --> DB_STS
            DB_STS --- DB_PVC

            K_SVC["Service: kafka<br/>ClusterIP (Headless)<br/> Port: 9092"]
            K_STS["StatefulSet: kafka-0<br/>Port: 9092"]
            K_PVC[("PVC: kafka-data<br/>20Gi SSD")]
            K_SVC --> K_STS
            K_STS --- K_PVC
        end

        GW_P1 & GW_P2 --> US_SVC & AS_SVC & LS_SVC
        US_P & AS_P & LS_P --> DB_SVC
        AS_P & LS_P <--> K_SVC
    end
```

---

## 4. Recommended Folder Structure for Production Manifests

```text
k8s/prod/
├── 00-namespace.yaml
├── 01-configmap.yaml
├── 02-secrets.yaml
├── 10-mysql-statefulset.yaml      # StatefulSet + PVC + Headless Service
├── 11-kafka-statefulset.yaml      # StatefulSet + PVC + Headless Service
├── 20-user-service.yaml           # Deployment + ClusterIP Service
├── 21-account-service.yaml        # Deployment + ClusterIP Service
├── 22-ledger-service.yaml         # Deployment + ClusterIP Service
├── 23-api-gateway.yaml            # Deployment + ClusterIP Service
└── 30-ingress.yaml                # External HTTPS entry point
```

*(Numbering files `00-`, `10-`, `20-`, `30-` is a common convention so `kubectl apply -f k8s/prod/` applies foundational objects like Namespaces and Secrets before Deployments.)*

---

## 5. Deep Dive: Kubernetes Networking & Service Files (The Hardest Part Made Simple)

Networking is where most beginners get stuck in Kubernetes. Let's demystify it completely.

### The Core Problem: Pod IPs Are Ephemeral
Suppose `api-gateway` needs to call `user-service`.
* When `user-service` starts, Kubernetes gives its Pod an IP like `10.244.1.15`.
* Ten minutes later, that Pod crashes or you deploy a new version. Kubernetes replaces it with a new Pod at `10.244.2.48`.
* If `api-gateway` hardcoded `10.244.1.15`, **everything breaks**.
* Worse: what if you have **3 replicas** of `account-service`? Which IP should `api-gateway` call?

### The Solution: A Kubernetes `Service`
A `Service` gives your Pods a **permanent virtual IP**, a **permanent DNS name**, and **automatic load balancing**.

How does a `Service` know which Pods belong to it? **Labels and Selectors!**
* In your `Deployment`, you stamp every `user-service` Pod with a label: `app: user-service`.
* In your `Service`, you write `selector: { app: user-service }`.
* Kubernetes constantly watches all Pods. Any healthy Pod with `app: user-service` is automatically added to the Service's load-balancer pool. Any crashing Pod is automatically removed.

### Understanding the 3 Ports in a Service File
This is the #1 source of confusion in K8s YAML:

```yaml
ports:
  - name: http
    port: 8081        # (1) The port OTHER services call (e.g. http://user-service:8081)
    targetPort: 8081  # (2) The port your Spring Boot app listens on INSIDE the container
    nodePort: 30081   # (3) ONLY for type: NodePort — port opened on the physical server (30000-32767)
```

* **`port`**: The "front desk" port of the Service itself.
* **`targetPort`**: The "office room" port inside the container (`SERVER_PORT`).
* **`nodePort`**: Optional external port on the host machine (only used if `type: NodePort`).

### The 4 Types of Kubernetes Services

| Service Type | Reachable From | When to Use It |
| :--- | :--- | :--- |
| **`ClusterIP`** *(Default)* | **Inside the cluster ONLY.** | **90% of your services.** `user-service`, `account-service`, `ledger-service`, and `api-gateway` (when behind an Ingress). Keeps internal microservices completely hidden from the internet. |
| **`ClusterIP` with `clusterIP: None` (Headless)** | Inside the cluster ONLY, returning direct Pod IPs instead of a load-balanced IP. | **StatefulSets** (`mysql`, `kafka`) where clients need to talk directly to `kafka-0.kafka.upay-prod.svc.cluster.local` instead of a random load-balanced replica. |
| **`NodePort`** | Outside the cluster via `<NodeIP>:<30000-32767>`. | Local testing (Minikube/Docker Desktop). Rarely used directly in production. |
| **`LoadBalancer`** | Outside the cluster via a Cloud Provider Load Balancer (AWS NLB/ELB, GCP LB). | Exposing an Ingress Controller or a single public gateway directly in the cloud. |

### How DNS Works Inside Kubernetes
Kubernetes runs an internal DNS server (**CoreDNS**). Whenever you create a `Service` named `user-service` in namespace `upay-prod`, CoreDNS automatically registers:
* Short name (inside the same namespace): **`user-service`**
* Full name (from any namespace): **`user-service.upay-prod.svc.cluster.local`**

That is why `api-gateway` can simply use `USER_SERVICE_URL=http://user-service:8081`—Kubernetes resolves `user-service` to the Service's ClusterIP and load-balances across all healthy `user-service` Pods!

---

## 6. File-by-File Production Manifests (With Line-by-Line Explanations)

### Step 1: Namespace, ConfigMap, and Secrets

**`00-namespace.yaml`**
```yaml
apiVersion: v1
kind: Namespace
metadata:
  name: upay-prod
```

**`01-configmap.yaml`** (Non-sensitive shared config)
```yaml
apiVersion: v1
kind: ConfigMap
metadata:
  name: upay-config
  namespace: upay-prod
data:
  USER_SERVICE_URL: "http://user-service:8081"
  ACCOUNT_SERVICE_URL: "http://account-service:8082"
  LEDGER_SERVICE_URL: "http://ledger-service:8083"
  KAFKA_BOOTSTRAP_SERVERS: "kafka-0.kafka:9092"
  DDL_AUTO: "validate" # In prod, use Flyway/Liquibase + validate, NEVER ddl-auto: update
  JWT_TTL_SECONDS: "3600"
```

**`02-secrets.yaml`** (Sensitive credentials — in real prod, managed by AWS Secrets Manager / HashiCorp Vault / Sealed Secrets, never committed in plaintext to Git)
```yaml
apiVersion: v1
kind: Secret
metadata:
  name: upay-secrets
  namespace: upay-prod
type: Opaque
stringData:
  DB_USERNAME: "root"
  DB_PASSWORD: "replace-with-strong-prod-password"
  JWT_SECRET: "replace-with-openssl-rand-base64-32-secret"
```

---

### Step 2: Stateful Storage Layer (`10-mysql-statefulset.yaml`)

Why a **StatefulSet** + **volumeClaimTemplates**?
* If `mysql-0` crashes and restarts on a different server, Kubernetes detaches the `20Gi` disk (`mysql-data-mysql-0`) from the old server and re-attaches it to the new server. **Zero data loss.**
* Note: In real cloud production (AWS/GCP/Azure), teams usually replace self-hosted MySQL with a managed database (**AWS RDS / Cloud SQL**) and self-hosted Kafka with **AWS MSK / Confluent Cloud**, while keeping all Spring Boot services in Kubernetes.

```yaml
apiVersion: v1
kind: Service
metadata:
  name: mysql
  namespace: upay-prod
spec:
  clusterIP: None          # Headless service -> gives stable DNS: mysql-0.mysql.upay-prod.svc.cluster.local
  selector:
    app: mysql
  ports:
    - port: 3306
      targetPort: 3306
---
apiVersion: apps/v1
kind: StatefulSet
metadata:
  name: mysql
  namespace: upay-prod
spec:
  serviceName: "mysql"     # Links to the Headless Service above
  replicas: 1
  selector:
    matchLabels:
      app: mysql
  template:
    metadata:
      labels:
        app: mysql
    spec:
      containers:
        - name: mysql
          image: mysql:8.0
          ports:
            - containerPort: 3306
          env:
            - name: MYSQL_ROOT_PASSWORD
              valueFrom:
                secretKeyRef:
                  name: upay-secrets
                  key: DB_PASSWORD
          volumeMounts:
            - name: mysql-data
              mountPath: /var/lib/mysql                 # Persists all DB tables on durable disk
            - name: mysql-init
              mountPath: /docker-entrypoint-initdb.d    # Runs init.sql on first boot
          resources:
            requests:
              memory: "512Mi"
              cpu: "250m"
            limits:
              memory: "1Gi"
              cpu: "1000m"
      volumes:
        - name: mysql-init
          configMap:
            name: upay-mysql-init
  volumeClaimTemplates:    # Automatically provisions a 20Gi PersistentVolumeClaim for mysql-0
    - metadata:
        name: mysql-data
      spec:
        accessModes: ["ReadWriteOnce"]
        resources:
          requests:
            storage: 20Gi
```

---

### Step 3: Stateless Microservice Deployment + Service (`21-account-service.yaml`)

Every Spring Boot service follows this exact template (just changing the name, image, port, and `DB_URL`). Notice three production essentials we added here:
1. **`replicas: 3`**: Matches our 3 Kafka partitions on `ledger.transaction.created`, so all 3 Pods process transfers in parallel! Because we used `FOR UPDATE SKIP LOCKED` on the outbox and `FOR UPDATE` on accounts, scaling to 3 replicas is 100% concurrency-safe.
2. **Probes (`readinessProbe` & `livenessProbe`)**:
    * **Readiness Probe:** Tells K8s *"Is this Pod ready to receive HTTP traffic?"* If it fails, K8s stops sending traffic to it without killing it.
    * **Liveness Probe:** Tells K8s *"Is this JVM deadlocked/frozen?"* If it fails, K8s restarts the container automatically.
3. **Resource Requests & Limits:** Prevents one runaway Java service from starving other Pods on the same server.

```yaml
apiVersion: apps/v1
kind: Deployment
metadata:
  name: account-service
  namespace: upay-prod
spec:
  replicas: 3
  strategy:
    type: RollingUpdate       # Zero-downtime deployments: brings up new Pods before terminating old ones
    rollingUpdate:
      maxUnavailable: 1
      maxSurge: 1
  selector:
    matchLabels:
      app: account-service
  template:
    metadata:
      labels:
        app: account-service  # Must match Service selector below!
    spec:
      containers:
        - name: account-service
          image: ghcr.io/yatin-2001/upay-account-service:1.0.0   # Versioned tag, never :latest in prod!
          ports:
            - containerPort: 8082
          env:
            - name: SERVER_PORT
              value: "8082"
            - name: DB_URL
              value: "jdbc:mysql://mysql-0.mysql:3306/account_service_db?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
            - name: DB_USERNAME
              valueFrom:
                secretKeyRef:
                  name: upay-secrets
                  key: DB_USERNAME
            - name: DB_PASSWORD
              valueFrom:
                secretKeyRef:
                  name: upay-secrets
                  key: DB_PASSWORD
            - name: KAFKA_BOOTSTRAP_SERVERS
              valueFrom:
                configMapKeyRef:
                  name: upay-config
                  key: KAFKA_BOOTSTRAP_SERVERS
          resources:
            requests:
              memory: "384Mi"
              cpu: "250m"
            limits:
              memory: "768Mi"
              cpu: "500m"
          readinessProbe:
            httpGet:
              path: /actuator/health
              port: 8082
            initialDelaySeconds: 20
            periodSeconds: 10
          livenessProbe:
            httpGet:
              path: /actuator/health
              port: 8082
            initialDelaySeconds: 40
            periodSeconds: 15
---
apiVersion: v1
kind: Service
metadata:
  name: account-service       # DNS name: http://account-service:8082
  namespace: upay-prod
spec:
  type: ClusterIP             # Internal only — only api-gateway can reach this
  selector:
    app: account-service      # Load-balances across all 3 healthy Pods above
  ports:
    - name: http
      port: 8082
      targetPort: 8082
```

---

### Step 4: External Entry Point (`30-ingress.yaml`)

Instead of exposing `user-service`, `account-service`, and `ledger-service` to the internet, **only `api-gateway`** is wired to the Ingress. The Ingress terminates HTTPS (TLS) and forwards clean HTTP traffic to `api-gateway:8080`.

```yaml
apiVersion: networking.k8s.io/v1
kind: Ingress
metadata:
  name: upay-ingress
  namespace: upay-prod
  annotations:
    nginx.ingress.kubernetes.io/proxy-body-size: "10m"
spec:
  ingressClassName: nginx
  rules:
    - host: api.upaybank.com
      http:
        paths:
          - path: /
            pathType: Prefix
            backend:
              service:
                name: api-gateway
                port:
                  number: 8080
```

---

## 7. End-to-End Production CI/CD Deployment Pipeline

In production, you never build Docker images on your laptop and manually copy them to servers. Here is the automated pipeline you would set up (e.g., with **GitHub Actions**):

```mermaid
flowchart LR
    GIT["1. Git Push to main"] --> TEST["2. CI: mvn test<br/>(JUnit 5 + Mockito)"]
    TEST --> BUILD["3. CI: docker build<br/>Tag with Git SHA"]
    BUILD --> PUSH["4. Push Images to Registry<br/>(Docker Hub/ECR)"]
    PUSH --> DEPLOY["5. CD: kubectl apply<br/>Update image tag"]
    DEPLOY --> ROLL["6. K8s Rolling Update<br/>a. Starts new Pod<br/>b. Healthcheck UP<br/>c. Stops old Pod"]
```

1. **Test Gate:** If any JUnit 5/Mockito unit test fails, the pipeline stops immediately.
2. **Immutable Image Tags:** Tag images with the Git commit SHA or version (`v1.0.42`), never `:latest`, so you can roll back instantaneously with `kubectl rollout undo deployment/account-service -n upay-prod`.
3. **Zero-Downtime Rollout:** Kubernetes starts 1 new Pod with `v1.0.42`, waits for `/actuator/health` to pass its `readinessProbe`, shifts traffic to it, and only then gracefully shuts down an old Pod.

---

## 8. Essential `kubectl` Cheat Sheet for Debugging

```bash
# View all Pods, Services, and Deployments in upay-prod
kubectl get all -n upay-prod

# Inspect why a Pod is stuck in CrashLoopBackOff or Pending
kubectl describe pod <pod-name> -n upay-prod

# Stream live Spring Boot logs from a Pod
kubectl logs -f <pod-name> -n upay-prod

# Scale account-service up to 3 replicas live
kubectl scale deployment account-service --replicas=3 -n upay-prod

# Roll back a bad deployment instantly
kubectl rollout undo deployment/account-service -n upay-prod

# Check which Pod IPs are currently registered behind a Service
kubectl get endpoints account-service -n upay-prod
```