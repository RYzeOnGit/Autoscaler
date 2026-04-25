# AutoScalerX - Predictive Autoscaling Brain

AutoScalerX is a Spring Boot service that predicts incoming traffic surges using an EWMA stream signal and scales compute capacity before users feel latency.

## Why this project stands out

- Predictive scaling logic instead of reactive CPU threshold scaling.
- Streaming-first design with Kafka ingestion and event-driven decisions.
- AWS-native actuation path (ECS `UpdateService`) plus CloudWatch metric emission.
- Built-in anti-thrashing safeguards: cooldown windows and asymmetric scale-down.
- Demo-ready profile that runs without Docker/Kafka/AWS for interviews and showcases.

## Architecture at a glance

1. Traffic metrics are produced (simulator or real source).
2. EWMA smooths noisy raw RPS into a prediction signal.
3. Decision engine maps signal to `SCALE_UP`, `SCALE_DOWN`, or `HOLD`.
4. Scaler updates desired task count and emits custom scaling telemetry.

## Quick Start (No Docker)

This is the fastest way to run the project locally.

```bash
cd code
mvn -Dmaven.repo.local=.m2 spring-boot:run -Dspring-boot.run.profiles=demo
```

Then in another terminal:

```bash
curl http://localhost:8081/api/status
```

You will see live fields like `smoothedRps`, `currentTasks`, `lastDecision`, and demo ticks.

## Full Stack Mode (Kafka + LocalStack)

From the `code` directory:

```bash
docker-compose up -d
mvn spring-boot:run
```

## Core Tech Stack

- Java 17
- Spring Boot 3
- Apache Kafka
- AWS ECS + CloudWatch (AWS SDK v2)
- Docker / Docker Compose
- Maven + JUnit

## Repository layout

- `code/` - application source, config, Docker Compose, and module-level docs.

---

For deep design notes, scaling policy rationale, and configuration details, see `code/README.md`.
