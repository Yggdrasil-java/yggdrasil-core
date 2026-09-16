# Yggdrasil Core

[![CI](https://github.com/Yggdrasil-Java/yggdrasil-core/actions/workflows/ci.yml/badge.svg)](https://github.com/Yggdrasil-Java/yggdrasil-core/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/Yggdrasil-Java/yggdrasil-core)](https://github.com/Yggdrasil-Java/yggdrasil-core/releases)
[![Java 25](https://img.shields.io/badge/Java-25-0B6E4F)](https://openjdk.org/projects/jdk/25/)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

Framework-agnostic **Java 25** real-time rule, behavioral profiling, governance, and parallel simulation engine inspired by **IBM Safer Payments**.

> Zero Spring, zero database driver, zero HTTP runtime dependencies — embed directly into any JVM application or use alongside the rest of the Yggdrasil platform.

## Ecosystem

| Repository | Purpose |
| --- | --- |
| **[yggdrasil-core](https://github.com/Yggdrasil-Java/yggdrasil-core)** | Pure Java 25 rule engine, 47 operators, RAM profiling, Virtual Threads backtesting |
| **[yggdrasil-backend](https://github.com/Yggdrasil-Java/yggdrasil-backend)** | Spring Boot 4 DDD REST API, SQLite/MongoDB, L1/L2 cache, JWT RBAC, 4-Eyes, OTLP |
| **[yggdrasil-frontend](https://github.com/Yggdrasil-Java/yggdrasil-frontend)** | Angular 19 visual studio, Rule Chip Studio, BPMN 2.0 flow, 7-step Wizard, APM |
| **[yggdrasil-infra](https://github.com/Yggdrasil-Java/yggdrasil-infra)** | Docker Compose, Kubernetes Helm Chart, AWS Terraform (`sa-east-1`), LGTM alerts, k6 |

## Key Capabilities

- **Pre-Compiled Execution (`CompiledRevision`)**: sorted rules, pre-parsed dot-paths, bounded regex cache, configurable `TraceLevel` (`FULL`, `MATCHED_ONLY`, `NONE`).
- **47 Categorized Operators**: numeric/comparison, text/regex, temporal/time-of-day, CIDR/geolocation (Haversine), collection, nullability, and `O(1)` case-insensitive Reference Lists.
- **Behavioral Profiling in RAM**: sliding-window **Counters** (11 aggregations incl. `STANDARD_DEVIATION`, `PERCENTILE_95`, `DISTINCT_COUNT`), **Precedents** (elapsed time, field change, geo travel speed km/h), and coalesced single-pass `findBatch` queries.
- **Champion / Challenger Governance**: immutable Champions, `ModelRevisionValidator` (tree depth & operator compatibility checks), and semantic `ModelRevisionDiffer`.
- **Parallel Backtesting (`SimulationEngine`)**: replays historical events across multiple Challengers concurrently using **Java 25 Virtual Threads**, reporting Catch Rate, FPR, Precision, and Decision Transition Matrices.

## Quick Start

```bash
mvn test
```

```java
RuleEngine engine = RuleEngine.builder().build();
CompiledRevision compiled = engine.compile(modelRevision);

EventRecord event = new EventRecord(
    "tx-2026-0001", "banco-pix", Instant.now(),
    Map.of("amount", 6500.0, "device", Map.of("country", "RU")),
    null
);

EvaluationResult result = engine.evaluate(compiled, event, EvaluationOptions.defaults());
```

## Maven Dependency (GitHub Packages)

```xml
<dependency>
    <groupId>dev.yggdrasil</groupId>
    <artifactId>yggdrasil-core</artifactId>
    <version>1.0.0</version>
</dependency>
```
