# AutoScalerX 🧠⚡
> Predictive Autoscaling Brain — scales AWS ECS services *before* traffic hits peak

[![Java](https://img.shields.io/badge/Java-17-orange)]()
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.2-green)]()
[![Kafka](https://img.shields.io/badge/Kafka-7.5-black)]()
[![AWS ECS](https://img.shields.io/badge/AWS-ECS%20%2F%20LocalStack-yellow)]()

## The Problem

Traditional autoscalers are **reactive** — they scale up *after* CPU/memory thresholds are breached. By then:
- Latency has already spiked
- Users have already had a bad experience
- The new instances take 30–90 seconds to become healthy

AutoScalerX is **predictive** — it detects rising traffic trends via streaming EWMA and scales up *before* the spike hits.

## Architecture

```
[Traffic Simulator / Real CloudWatch Metrics]
              │
              ▼
    ┌─────────────────┐
    │  Kafka Topic    │  metrics-stream
    │  (RPS readings) │
    └────────┬────────┘
             │
             ▼
    ┌─────────────────────────────┐
    │   Spring Boot Consumer      │
    │                             │
    │  rawRps → EWMA Engine       │  α=0.3 smoothing
    │         → isSpikeDetected?  │  threshold=600 RPS
    └────────┬────────────────────┘
             │
      ┌──────┴──────┐
      ▼             ▼
  SCALE UP      SCALE DOWN        (with 60s cooldown to prevent thrashing)
      │             │
      ▼             ▼
    ┌───────────────────┐
    │  AWS ECS           │  UpdateService → desiredCount
    │  (LocalStack local)│
    └───────────────────┘
             │
             ▼
    ┌───────────────────┐
    │  CloudWatch        │  Custom metric: ScalingAction
    │  (LocalStack local)│
    └───────────────────┘
```

## The EWMA Algorithm

**Formula:** `S_t = α * X_t + (1 - α) * S_(t-1)`

| Parameter | Value | Effect |
|---|---|---|
| α (alpha) | 0.3 | Balances reactivity vs stability |
| Spike threshold | 600 RPS | Triggers scale-up |
| Scale-down threshold | 240 RPS | (40% of spike threshold) |
| Cooldown | 60 seconds | Prevents thrash flapping |

**Why EWMA over a simple moving average?**
- No fixed window size needed — O(1) memory
- Recent data is naturally weighted higher
- Single tunable knob (alpha)
- Derivable on a whiteboard in 2 minutes

## Quick Start

```bash
# 1. Start all dependencies
docker-compose up -d

# 2. Wait for LocalStack and Kafka to be healthy
docker-compose ps

# 3. Bootstrap LocalStack resources
aws --endpoint-url=http://localhost:4566 ecs create-cluster \
  --cluster-name autoscalerx-cluster

# 4. Run the app
./mvnw spring-boot:run

# 5. Watch the logs — you'll see EWMA values and scaling events
# 6. Check status endpoint
curl http://localhost:8081/api/status
```

## Key Design Decisions

### Cooldown Period
Without a cooldown, a noisy metric can cause rapid scale-up/down cycles ("thrashing") that:
- Waste money spinning tasks up and down
- Destabilize the service during the transition

60 seconds prevents this — tunable in `application.yml`.

### Conservative Scale-Down
Scale-down threshold is set at **40% of spike threshold** (not 50%, not 99%). This asymmetry is intentional:
- Scale-up aggressively to protect user experience
- Scale-down conservatively to avoid premature reduction

### LocalStack → Real AWS
Switching is a one-line config change. Remove `endpoint: http://localhost:4566` from `application.yml` and add real IAM credentials. The application code doesn't change at all.

## Switching to Real AWS

```yaml
# application-prod.yml
autoscalerx:
  aws:
    endpoint:          # empty = real AWS
    region: ca-central-1
```

Required IAM permissions:
```json
{
  "Effect": "Allow",
  "Action": [
    "ecs:UpdateService",
    "ecs:DescribeServices",
    "cloudwatch:PutMetricData"
  ],
  "Resource": "*"
}
```

## Running Tests

```bash
./mvnw test
```

Tests cover:
- EWMA formula correctness
- Single noisy spike does NOT trigger scale-up (anti-flap proof)
- Sustained spike DOES trigger detection
- Reset behaviour
- Low-load detection

## Tech Stack

| Layer | Technology |
|---|---|
| Framework | Spring Boot 3.2 |
| Streaming | Apache Kafka |
| AWS Compute | ECS (LocalStack in dev) |
| Observability | CloudWatch custom metrics |
| Containerization | Docker + Docker Compose |
| Language | Java 17 |
| Build | Maven |
