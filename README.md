✅ README.md
# Centralized Logging System (Java + Spring Boot + WebFlux + Docker)

A fully containerized real-time log aggregation system consisting of:

- **log-server**: Stores logs and provides APIs for querying & metrics
- **log-collector**: Accepts logs via TCP or HTTP, enriches, filters, forwards
- **log-client**: Simulated Linux/Windows client generating random logs

The project uses **Spring Boot 3**, **Reactor Netty**, and **Docker Compose**.

---

## 1. Architecture



┌─────────────┐ TCP/HTTP ┌────────────────┐ HTTP/JSON ┌──────────────┐
│ log-client │ ───────────────▶ │ log-collector │ ───────────────────▶ │ log-server │
└─────────────┘ └────────────────┘ └──────────────┘
▲ │ │
└────────────────────────────────────┴──────── Logs stored as JSONL ──────────┘


---

## 2. Features

### ✅ log-server
- Stores logs in `logs.jsonl`
- Provides `/logs` filter API
- Provides `/metrics` API
- Stores log counts per severity/category

### ✅ log-collector
- Accepts logs via TCP (stream)
- HTTP fallback `/ingest-tcp-fallback`
- Parses JSON, enriches, blacklists, forwards
- Maintains internal metrics

### ✅ log-client
- Generates random logs
- Sends over TCP
- Supports Linux & Windows profiles

---

## 3. Run the entire system (Docker Compose)

### **Step 1: Build all images**
```sh
docker-compose build

Step 2: Start all services
docker-compose up -d

Step 3: Verify
docker-compose ps


You should see:

log-server (healthy)

log-collector (healthy)

log-client-linux (healthy)

log-client-windows (healthy/unhealthy accepted)

4. Accessing the APIs
✅ log-server runs on:
http://localhost:8083

5. API Usage (curl/Postman examples)
✅ 1. Fetch latest logs
GET /logs


Example:

curl "http://localhost:8083/logs?limit=20"

✅ 2. Filter logs

Filter by:

service

level

username

is.blacklisted

limit

sort

Example: filter by severity

curl "http://localhost:8083/logs?level=ERROR"


Example: filter by username

curl "http://localhost:8083/logs?username=mukesh"


Example: blacklisted only

curl "http://localhost:8083/logs?is.blacklisted=true"

✅ 3. Get server metrics
GET /metrics


Example:

  curl http://localhost:8083/metrics


Response:

{
  "total.logs.received": 3500,
  "logs.by.event.category": {
    "login.audit": 1200,
    "logout.audit": 900
  },
  "logs.by.severity": {
    "INFO": 2000,
    "WARN": 900,
    "ERROR": 600
  }
}

6. Testing the TCP collector manually
Send a fake log over TCP:
nc localhost 9000 <<EOF
{"timestamp":"2025-01-01T10:00:00Z","username":"mukesh","severity":"INFO","service":"auth","event.category":"login.audit","message":"login ok"}
EOF


It should appear in:

http://localhost:8083/logs

7. Log Storage

Inside log-server container:

/data/logs.jsonl


On your host (docker volume):

docker volume inspect logdata


Preview logs:

docker exec -it log-server cat /data/logs.jsonl

8. Stopping & Cleaning
Stop:
docker-compose down

Delete volumes:
docker-compose down -v

9. Project Structure
centralized-logging-system/
│
├── log-server/
│   ├── src/main/java/...
│   ├── Dockerfile
│
├── log-collector/
│   ├── src/main/java/...
│   ├── Dockerfile
│
├── log-client/
│   ├── src/main/java/...
│   ├── Dockerfile
│
└── docker-compose.yml

10. Health Endpoints

Each service exposes:

/actuator/health


Check:

curl http://localhost:8083/actuator/health
curl http://localhost:8082/actuator/health
curl http://localhost:8081/actuator/health