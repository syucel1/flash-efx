---
title: "02 · Architecture Overview"
subtitle: "turing-efx design phase"
---

# 1. Architecture stack

![turing-efx architecture stack](../diagrams/architecture-stack.svg)

The platform is layered so that each layer only depends on the layers beneath it:

| Layer | What lives there |
|---|---|
| Clients | API clients on FIX, users of the bank portal, hosted venues and multi-dealer platforms. |
| Distribution | Three gateways. They translate between external protocols and the internal model, and hold session state only. |
| Market-making core | `quote-engine` (shape and publish) and `deal-engine` (vet and accept). The only place where client prices and deal decisions are made. |
| Pricing inputs & intervention | `spot-rate-composer`, `forward-curve-engine`, `dealer-intervention-service`. They feed the core but never talk to clients. |
| Post-trade & reference | `deal-capture-service`, `reference-config-service`. |
| Desk & operations UIs | Forward curve console, dealer intervention console, reference config console. |
| Common | `conduit` messaging abstraction, domain model, codecs, clocks, reference-config client, test kit. |
| Transport bindings | Chronicle Queue (journalled streams), Chronicle Map (shared keyed state), Aeron (later). |
| Runtime | JVM with pinned threads, busy-spin pricing loops, off-heap memory, time-synchronised hosts. |

# 2. Component diagram

```mermaid
flowchart TB
  subgraph EXT_IN["Upstream"]
    CORELAD["Core ladder feed<br/>(quant repo)"]
    SKEW["Skew signals<br/>(hedging repo)"]
    BRK["Broker curve feed"]
  end

  subgraph INPUTS["Pricing inputs"]
    SRC["spot-rate-composer"]
    FCE["forward-curve-engine"]
    FCC["forward-curve-console"]
  end

  subgraph MMC["market-making-core"]
    QE["quote-engine"]
    DE["deal-engine"]
  end

  subgraph HUMAN["Dealer intervention"]
    DIS["dealer-intervention-service"]
    DIC["dealer-intervention-console"]
  end

  subgraph REF["Reference"]
    RCS["reference-config-service"]
    RCC["reference-config-console"]
    DB[("config store")]
  end

  subgraph GW["Distribution"]
    FIXG["fix-client-gateway"]
    PORT["client-portal-gateway"]
    VEN["venue-api-gateway"]
  end

  DCS["deal-capture-service"]
  SETQ[["settlement hand-off queue"]]
  CL(("Clients"))

  CORELAD --> SRC
  SKEW --> SRC
  BRK --> FCE
  FCC <--> FCE
  SRC -->|spot ladder| QE
  FCE -->|forward points| QE
  QE <--> DE
  QE -->|ticket| DIS
  DIS -->|dealer events| QE
  DIS <--> DIC
  RCC --> RCS
  RCS --> DB
  RCS -.->|snapshots + deltas| MMC
  RCS -.-> SRC
  RCS -.-> DIS
  QE -->|quotes| FIXG & PORT & VEN
  FIXG & PORT & VEN -->|requests / orders| QE
  FIXG & PORT & VEN --> CL
  DE -->|accepted deal| DCS
  DCS --> SETQ
  DCS -->|deal stream| HEDGE["hedging repo"]
```

# 3. The three main journeys

## 3.1 Streaming price to client

1. The upstream core ladder tick arrives at `spot-rate-composer`, which applies desk controls (widen, skew, emergency pull) and the latest hedge skew, and publishes the **spot ladder**.
2. `quote-engine` runs the ladder through the **band graph** (per pair, per pricing band) and then the **distribution graph** (per channel and size-ladder profile) — see document 05.
3. The final client ladder passes the **safety gate** (sanity, rounding), is stamped with a quote key and stored in the **quote ring cache**.
4. The **quote dispatcher** sends it to every subscribed gateway, which converts it to FIX, portal JSON or venue API calls.

## 3.2 Client request for quote (RFQ), auto or dealer-priced

1. A gateway delivers a quote request. **Request intake** validates and enriches it, checks pricing switches and admission rules.
2. The **route decider** picks **auto** or **dealer intervention** (document 06).
3. Auto: the request subscribes to the distribution graph and quotes flow back until the client trades, passes or the request times out.
4. Dealer: a **ticket** goes to `dealer-intervention-service`, which offers it to the desk roster for that pair; a dealer claims and prices it (document 09).

## 3.3 Deal

1. The client hits a quote (or sends a limit / market order). The gateway hands it to `deal-engine`.
2. `deal-engine` finds the quote in the ring cache and runs the **vetting pipeline** on one of several single-threaded **vetting lanes** (document 08).
3. Streaming deals may wait in a **hold window** for post-hold checks; RFQ deals skip it.
4. On accept, the deal goes to `deal-capture-service`, the client gets a fill, and the deal is published on the deal stream. On reject, the client gets a reject with a reason and reserved credit is released.

# 4. Deployment view

```mermaid
flowchart LR
  subgraph H1["Pricing host (pinned cores)"]
    SRC1["spot-rate-composer"]
    QE1["quote-engine"]
    DE1["deal-engine"]
  end
  subgraph H2["Edge hosts"]
    FG["fix-client-gateway"]
    PG["client-portal-gateway"]
    VG["venue-api-gateway"]
  end
  subgraph H3["Services hosts"]
    FCE2["forward-curve-engine"]
    DIS2["dealer-intervention-service"]
    DCS2["deal-capture-service"]
    RCS2["reference-config-service"]
  end
  subgraph H4["UI tier"]
    UI["web consoles"]
  end
  H1 <-->|IPC first, network later| H2
  H1 <--> H3
  H3 <--> H4
```

* Phase 1 co-locates the pricing components on one host and connects them through shared-memory Chronicle Queues and Maps.
* Gateways and services can sit on other hosts; cross-host links use Chronicle Queue replication in phase 1 and Aeron UDP in phase 2, chosen per channel in configuration.
* Each core component runs as **primary + warm standby** that tails the same journal; failover is a role switch, not a restart (document 14).

# 5. Technology baseline (proposed, to confirm)

| Concern | Proposal |
|---|---|
| Language & build | Java 21, Gradle multi-module build, one module per directory |
| Messaging | `conduit` abstraction; Chronicle Queue + Chronicle Map bindings first; Aeron binding second |
| Encoding | Flyweight binary codecs generated from schemas (SBE-style); no allocation on the hot path |
| Concurrency | Single-writer event loops; ring-buffer lanes for deal vetting |
| FIX | A FIX engine library behind the gateway's session port, chosen in the build phase |
| UIs | Web UIs (TypeScript) served by a thin UI back end per console, WebSocket for live data |
| Config store | Relational database behind `reference-config-service` only |
| Observability | Structured event log on `conduit`, latency histograms per hop, health endpoints |
