---
title: "01 · Scope, Context and Repository Boundaries"
subtitle: "turing-efx design phase"
---

# 1. Purpose

turing-efx is an electronic FX market-making and execution platform. It takes a composed spot price ladder and a forward curve, shapes them into client-specific price ladders, publishes them to clients over three distribution routes, accepts client deals against those prices, lets desk dealers step in on requests that need a human, and captures every accepted deal for downstream processing.

This document fixes **what this repository builds**, **what it consumes from other repositories**, and **what it hands over** to them. Everything else in the design set hangs off these boundaries.

# 2. The platform in one picture

```mermaid
flowchart LR
  subgraph UP["Upstream repositories (not built here)"]
    QM["Quant pricing &amp; aggregation<br/>(core ladder feed)"]
    HS["Hedging stack<br/>(exposure + auto-hedge)"]
    BC["Broker curve feed"]
  end

  subgraph CORE["turing-efx (this repository)"]
    SRC["spot-rate-composer"]
    FCE["forward-curve-engine"]
    MMC["market-making-core<br/>quote-engine + deal-engine"]
    DIS["dealer-intervention-service"]
    DCS["deal-capture-service"]
    RCS["reference-config-service"]
    GW["3 client gateways"]
  end

  subgraph DOWN["Downstream (not built here)"]
    SET["Settlement &amp; back office"]
  end

  CL["Clients"]

  QM -->|core ladder| SRC
  HS -->|skew signals| SRC
  BC -->|curve points| FCE
  SRC -->|spot ladder| MMC
  FCE -->|forward points| MMC
  MMC <-->|tickets / dealer prices| DIS
  MMC -->|accepted deals| DCS
  RCS -->|config snapshots| MMC
  MMC <-->|quotes / requests / orders| GW
  GW <--> CL
  DCS -->|deal documents| SET
  DCS -->|deal stream| HS
```

# 3. In scope

| Area | Component (directory) | Responsibility in one line |
|---|---|---|
| Core | `market-making-core/quote-engine` | Turns spot ladder + forward points into client price ladders, publishes quotes. |
| Core | `market-making-core/deal-engine` | Receives client orders against quotes, vets them (incl. hold window), accepts or rejects. |
| Pricing input | `spot-rate-composer` | Entry point of the platform: composes the spot ladder from the upstream core ladder, desk controls and hedge skews. |
| Pricing input | `forward-curve-engine` | Builds forward points per pair and tenor from broker curves and desk inputs. |
| UI | `forward-curve-console` | Forward desk screen: overrides, skews, broken dates, turns, emergency pull. |
| Intervention | `dealer-intervention-service` | Routes requests that need a human to the right dealers, relays their prices and decisions. |
| UI | `dealer-intervention-console` | Dealer screen to claim, price, pass, withdraw and confirm tickets; live RFQ watch. |
| Post-trade | `deal-capture-service` | Persists accepted deals, builds the deal document, hands it to settlement. |
| Reference | `reference-config-service` + client library | Clients, accounts, channels, profiles, limits, thresholds, trading switches. |
| UI | `reference-config-console` | Onboarding and configuration screens, trading switches, circuit-breaker settings. |
| Distribution | `fix-client-gateway` | Direct FIX sessions with clients. |
| Distribution | `client-portal-gateway` | Bank-owned single-dealer portal (own UI) over WebSocket. |
| Distribution | `venue-api-gateway` | Hosted venues and multi-dealer platforms reached through their APIs. |
| Shared | `common/*` | Messaging abstraction (`conduit`), domain model, codecs, clocks, reference-config client, test kit. |

# 4. Out of scope (other repositories / teams)

| Area | Why it is outside | Interface with turing-efx |
|---|---|---|
| Market data aggregation, quant pricing models, cross-rate construction | Pre-spot pricing belongs to the quant repository. | Publishes a **core ladder** stream per pair onto `conduit`. |
| Exposure keeping, hedge models, auto-hedger, hedge order routing | Owned by the hedging team. **Never talks to the market-making core directly.** | Sends **skew signals** to `spot-rate-composer`; subscribes to the **deal stream** from `deal-capture-service`. |
| Settlement, confirmations, back office | Owned by operations technology. | Consumes **deal documents** from the durable settlement hand-off queue. |
| Venue connectivity for hedging | Part of the hedging stack. | None. |

# 5. Proposed repository split

| # | Repository | Contents | Owner |
|---|---|---|---|
| 1 | **turing-efx** (this) | Everything in section 3. | Core e-trading team |
| 2 | turing-efx-quant | Aggregation, quant models, cross-rate construction, market data service. | Quant team |
| 3 | turing-efx-hedging | Exposure server, hedge model, auto-hedger, hedge routing. | Hedging team |
| 4 | turing-efx-contracts *(optional)* | Message schemas shared by 1–3, versioned and published as an artifact. | Jointly owned |

Until a contracts repository exists, the schemas live in `common/domain` and `common/codec` here and are published as a versioned artifact for repositories 2 and 3.

# 6. Design principles

1. **One writer per piece of state.** Each ladder, quote cache and deal is mutated by exactly one thread; others read snapshots.
2. **Transport is a detail.** Components speak to `conduit` interfaces; Chronicle Queue / Map first, Aeron later, with no business-code change.
3. **Every price leaves through a safety gate.** No path from a pricing node to a client skips the final sanity and rounding gate.
4. **Humans are a route, not an exception.** Dealer intervention is a first-class flow with its own state machine and timers.
5. **Deterministic and replayable.** All inputs to the core are journalled so a day can be replayed to reproduce any price or decision.
6. **Configuration is data.** Spreads, limits, thresholds and switches come from `reference-config-service` and change live, without deploys.
