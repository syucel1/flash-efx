# 10 · Spot Rate Composer, Forward Curve Engine and Console

> spot-rate-composer · forward-curve-engine · forward-curve-console

## 1. Spot rate composer

The spot rate composer is the **entry point** of turing-efx. Everything before it (aggregation, quant models, cross-rate construction) lives in the quant repository.

```mermaid
flowchart LR
  CL["core ladder<br/>(quant repo)"] --> IN["CoreLadderInbox<br/>staleness + sequence checks"]
  SK["skew signals<br/>(hedging repo)"] --> SKA["HedgeSkewApplier"]
  DC["desk controls<br/>(widen · skew · pull)"] --> DCA["DeskControlApplier"]
  IN --> SKA --> DCA --> SG["SpotSanity<br/>crossed · jump · age"]
  SG --> OUT["publish spot ladder<br/>stream + latest-value state"]
  HB["source heartbeats"] --> LV["LivenessMonitor"]
  LV --> OUT
  classDef ext fill:#f8fafc,stroke:#94a3b8,color:#334155
  classDef pricing fill:#e8f1fe,stroke:#2563eb,color:#1e3a8a
  class CL,SK ext
  class IN,SKA,DC,DCA,SG,OUT,HB,LV pricing
```

| Part | Responsibility |
|---|---|
| **CoreLadderInbox** | Reads the upstream ladder per pair, drops out-of-order and stale ticks. |
| **HedgeSkewApplier** | Applies the latest bid/ask skew from the hedging stack. This is the **only** way hedging influences client prices; the hedging stack never talks to the market-making core. |
| **DeskControlApplier** | Applies spot desk widen, skew and emergency pull, set through the control API. |
| **SpotSanity** | Rejects crossed ladders and implausible jumps from the previous tick; marks the ladder indicative if any input is stale. |
| **LivenessMonitor** | Tracks upstream and hedging heartbeats; the quote engine's BandEmitter uses this status. |

Desk controls are exposed through a control API on conduit state. Which screen hosts the spot controls is open question Q-10-1.

## 2. Forward curve engine

```mermaid
flowchart LR
  BF["broker curve feed"] --> BI["BrokerCurveInbox"]
  DS["desk curve sheet<br/>(uploaded or live-linked)"] --> DSI["DeskSheetInbox"]
  FC["forward-curve-console"] --> OV["DeskOverrides<br/>emergency pull · override ·<br/>skew · broken dates · turns"]
  BI & DSI --> MRG["CurveBlender<br/>source priority per tenor"]
  OV --> MRG
  MRG --> INT["TenorInterpolator<br/>standard tenors → any value date"]
  INT --> TN["TurnAdjuster<br/>month / quarter / year-end turns"]
  TN --> SPR["TenorSpreader<br/>bid/ask points per tenor"]
  SPR --> PUB["publish forward points<br/>(pair + tenor → points)"]
  classDef ext fill:#f8fafc,stroke:#94a3b8,color:#334155
  classDef pricing fill:#e8f1fe,stroke:#2563eb,color:#1e3a8a
  class BF,BI ext
  class DS,DSI,FC,OV,MRG,INT,TN,SPR,PUB pricing
```

| Part | Responsibility |
|---|---|
| **BrokerCurveInbox** | Mid points per standard tenor from the external broker feed. |
| **DeskSheetInbox** | Desk-maintained curve sheet; one source per pair can be chosen as master. |
| **CurveBlender** | Chooses the source per pair and tenor by priority; applies desk overrides. |
| **TenorInterpolator** | Interpolates to any value date, including broken dates. |
| **TurnAdjuster** | Adds turn adjustments across month-, quarter- and year-end. |
| **TenorSpreader** | Turns mid points into bid/ask points with the tenor spread schedule. |
| **Publication** | Latest-value state keyed by pair and tenor, plus a stream for audit. Read by the quote engine's ForwardComposer and the deal engine. |

## 3. Forward curve console

| Screen | What the forward desk does there |
|---|---|
| Curve grid | Pairs × tenors with source, mid points, spread, final bid/ask; overridden cells are highlighted. |
| Overrides | Override a tenor's mid or spread, with expiry. |
| Skews | Shift a pair's curve or a tenor range up or down. |
| Broken dates | Add or adjust specific value dates. |
| Turns | Maintain turn adjustments per pair and date. |
| Emergency pull | Pull forward pricing for a pair or tenor range (prices go indicative). |
| Audit | Who changed what and when. |

The console talks to a thin UI back end that writes `desk.forward-controls` and reads the published curve.
