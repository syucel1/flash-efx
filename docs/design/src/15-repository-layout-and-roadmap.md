# 15 · Repository Layout, Roadmap and Open Questions

> turing-efx design phase

## 1. Repository layout

```
turing-efx/
├── common/
│   ├── conduit/                 messaging abstraction (api, chronicle, aeron, inmem, config)
│   ├── domain/                  shared model: ladders, instruments, requests, quotes, orders, deals
│   ├── codec/                   flyweight binary codecs generated from schemas
│   ├── chrono/                  clock abstraction for live and replay
│   ├── refdata-client/          snapshot + delta client for reference config
│   ├── gateway-kit/             session manager, throttles, id mapping for the gateways
│   └── testkit/                 scripted clients, dealers, recorded ladders, replay harness
├── market-making-core/
│   ├── quote-engine/            band graph, distribution graph, intake, routing, quote cache, dispatch
│   └── deal-engine/             order intake, vetting lanes, hold window, accept / reject
├── spot-rate-composer/
├── forward-curve-engine/
├── forward-curve-console/
├── dealer-intervention-service/
├── dealer-intervention-console/
├── deal-capture-service/
├── reference-config-service/
├── reference-config-console/
├── fix-client-gateway/
├── client-portal-gateway/
├── venue-api-gateway/
└── docs/
    └── design/                  this design set: src (markdown), html, pdf, diagrams
```

## 2. Dependency rules

```mermaid
flowchart TB
  APPS["all services, engines, gateways"] --> COMMON["common/*"]
  UIS["consoles (UI back ends)"] --> COMMON
  MMC["market-making-core"] -.->|"never depends on"| OTHERS["other services' code"]
  COMMON --> T["transport libraries<br/>(only inside conduit bindings)"]
  classDef core fill:#fde9f2,stroke:#db2777,color:#831843
  classDef ext fill:#f8fafc,stroke:#94a3b8,color:#334155
  classDef gateway fill:#fff4e0,stroke:#d97706,color:#78350f
  classDef human fill:#e6fbf7,stroke:#0d9488,color:#134e4a
  classDef msg fill:#eef0ff,stroke:#4f46e5,color:#312e81
  class MMC,OTHERS core
  class T ext
  class APPS gateway
  class UIS human
  class COMMON msg
```

1. Components depend on `common/*` only — never on each other's code. They talk through conduit channels.
2. Only `common/conduit/conduit-chronicle` and `conduit-aeron` import transport libraries.
3. Message schemas live in `common/domain` + `common/codec` and are versioned; breaking changes need a new schema version.

## 3. Roadmap

| Phase | Scope | Exit criteria |
|---|---|---|
| 0 · Design (this branch) | Design set, repository skeleton, boundaries agreed. | Design reviewed and signed off; open questions answered. |
| 1 · Foundations | `conduit` (api, chronicle, inmem), domain, codec, chrono, refdata client, testkit. | Component tests run on in-memory and Chronicle bindings. |
| 2 · Streaming spine | spot-rate-composer, quote-engine (band + distribution graphs, safety gate, ring cache, dispatch), fix-client-gateway. | Streaming prices to a test FIX client at target latency. |
| 3 · Deals | deal-engine (lanes, rules, hold window), deal-capture-service. | Streaming and auto RFQ deals end to end, captured and handed off. |
| 4 · RFQ and intervention | Intake + routing, dealer-intervention-service and console, RFQ watch. | All four dealer flows (priced, passed, client cancel, withdraw). |
| 5 · Forwards & swaps | forward-curve-engine + console, ForwardComposer, swap vetting. | Outright and swap RFQs priced and dealt. |
| 6 · Config & distribution | reference-config-service + console, client-portal-gateway, venue-api-gateway. | Onboard a client and channel end to end from the console. |
| 7 · Aeron | `conduit-aeron`, dual-write migration, cut-over per channel. | Same tests pass on Aeron; latency at or better than phase 1. |

## 4. Open questions

| Id | Question | Needed by |
|---|---|---|
| Q-06-1 | Exact behaviour of the auto-only threshold when a pair is in MANUAL: auto-price below it, and dealer or decline above it? | Phase 4 |
| Q-09-1 | Offer, price-validity and confirm timeouts for dealer intervention. | Phase 4 |
| Q-10-1 | Where the spot desk controls (widen, band skew, emergency pull) live: a panel in an existing console or a separate spot desk console? | Phase 2 |
| Q-10-2 | Forward curve source priority per pair (broker feed vs desk sheet) and override expiry rules. | Phase 5 |
| Q-11-1 | Deal document schema and hand-off queue contract with settlement. | Phase 3 |
| Q-13-1 | Which venues are in the first release of venue-api-gateway, and their protocols. | Phase 6 |
| Q-14-1 | Hold window values per client tier and disclosure wording. | Phase 3 |
| Q-15-1 | Contracts repository now, or schemas published from this repository first? | Phase 1 |
| Q-15-2 | UI technology choice confirmed (web, TypeScript) and single sign-on integration. | Phase 4 |
