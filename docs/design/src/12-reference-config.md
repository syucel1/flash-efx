# 12 · Reference Config Service, Client Library and Console

> reference-config-service · common/refdata-client · reference-config-console

## 1. Summary

All static and slow-moving configuration lives behind one service. It owns the database; nobody else reads it. Every other component embeds the **refdata client**, which loads a snapshot at start-up and then applies deltas live.

```mermaid
flowchart LR
  UI["reference-config-console"] -->|commands| API["Config API<br/>(validate, version, approve)"]
  API --> DB[("config store")]
  API --> PUBS["Snapshot + delta publisher"]
  PUBS -->|"refdata.snapshot (state)"| RC["refdata-client<br/>(in every component)"]
  PUBS -->|"refdata.delta (stream)"| RC
  RC --> C1["market-making-core"]
  RC --> C2["spot-rate-composer"]
  RC --> C3["dealer-intervention-service"]
  RC --> C4["gateways"]
  classDef gateway fill:#fff4e0,stroke:#d97706,color:#78350f
  classDef human fill:#e6fbf7,stroke:#0d9488,color:#134e4a
  classDef pricing fill:#e8f1fe,stroke:#2563eb,color:#1e3a8a
  classDef ref fill:#f1ecfe,stroke:#7c3aed,color:#4c1d95
  class C4 gateway
  class C3 human
  class C2 pricing
  class UI,API,DB,PUBS,RC,C1 ref
```

## 2. What it holds

| Domain | Examples |
|---|---|
| Clients & accounts | Legal entity, accounts, allocations, enablement per product and flow (RFQ / stream), region. |
| Channels | Gateway, session, venue, which band each pair uses, size-ladder profile per pair. |
| Bands | Spread scale, reference half-spread, balance factor, decay half-life. |
| Instruments | Pairs, tick size, precision, tenors, holidays reference. |
| Acceptance profiles | Max deal size, mid tolerance, hold window, throttle. |
| Exposure profiles | Spot, forward and tenor limits. |
| Flow limits | By region and instrument. |
| Thresholds | Auto-only threshold, RFQ response window, hand-off window. |
| Desk roster | Dealer coverage by pair, product, region. |
| Trading switches | Engine / channel / pair: AUTO, MANUAL, OFF. |
| Circuit breakers | Outbound message rate, open quotes, net amount rate, price-vs-mid. |

## 3. Change rules

* Every change is a versioned command with author and reason; nothing is overwritten.
* Risky changes (limits, switches to AUTO, spread scale) can require a second approver.
* Deltas carry the new version; clients apply them in order and can refuse a gap (then reload the snapshot).
* Changes take effect at the next batch boundary in the pricing loop.

## 4. Console

| Area | Screens |
|---|---|
| Onboarding | New client wizard: entity, accounts, enablement, channel mapping, profiles. |
| Spreading | Bands, channel-to-band mapping, size-ladder profiles. |
| Limits & thresholds | Acceptance, exposure and flow limits; auto-only thresholds. |
| Trading controls | Switch engine, channel or pair between AUTO, MANUAL and OFF; circuit-breaker settings. |
| Desk roster | Coverage grid for dealer intervention. |
| History | Version history and diff for any entity; approvals queue. |
