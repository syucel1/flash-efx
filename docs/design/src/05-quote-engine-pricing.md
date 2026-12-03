# 05 · Quote Engine — Pricing Pipeline

> market-making-core/quote-engine

## 1. Summary

The quote engine turns each **spot ladder** tick into **client ladders** for every channel that prices that pair. It does this in two graphs that run on the same single-threaded **pricing loop**:

1. **Band graph** — one per pair. Produces one ladder per **band** (pricing variant).
2. **Distribution graph** — one per channel and pair. Cuts a band ladder to the channel's sizes, adds forward points for outrights and swaps, and passes the **safety gate**.

Graphs are built at start-up from reference config and rewired live when config changes.

![Price path through the quote engine](../diagrams/price-path-light.svg)

## 2. Wiring

```mermaid
flowchart TB
  SL["spot ladder tick<br/>(conduit: price.spot-ladder)"] --> BR["BandRouter&lt;pair&gt;"]
  BR --> BF["BatchFence<br/>(begin batch)"]
  BF --> B1["BandLane: direct"]
  BF --> B2["BandLane: venue"]
  BF --> B3["BandLane: rfq"]
  B1 & B2 & B3 --> BE["BatchFence<br/>(end batch)"]
  BE --> D1["DistributionGraph&lt;channel A, pair&gt;"]
  BE --> D2["DistributionGraph&lt;channel B, pair&gt;"]
  BE --> D3["DistributionGraph&lt;channel C, pair&gt;"]
  D1 & D2 & D3 --> QH["Quote handling<br/>(document 07)"]
  classDef core fill:#fde9f2,stroke:#db2777,color:#831843
  classDef pricing fill:#e8f1fe,stroke:#2563eb,color:#1e3a8a
  class BR,BF,B1,B2,B3,BE,D1,D2,D3,QH core
  class SL pricing
```

* **BandRouter** keeps, per pair, the bands configured for it and the amounts each band is subscribed for. It copies the incoming ladder and records the incoming mid as the **mid anchor**.
* **BatchFence** opens a batch before the bands run and closes it after the last one, so a distribution graph never publishes a half-updated set of bands. Each batch has an incrementing batch id.

## 3. Band lane nodes

Each band lane is an ordered list of nodes. Every node reads the ladder, writes the ladder, and may mark rungs indicative.

```mermaid
flowchart TB
  subgraph R1[" "]
    direction LR
    IN["band ladder<br/>(copy of spot ladder)"] --> N1["1 SpreadScaler"] --> N2["2 BandSkew"] --> N3["3 InsideMarketFloor"]
  end
  subgraph R2[" "]
    direction LR
    N4["4 WideningOverlay"] --> N5["5 HalfSpreadBalancer"] --> N6["6 PullOverlay"]
  end
  subgraph R3[" "]
    direction LR
    N7["7 AvailabilityDecay"] --> N8["8 TickAligner"] --> N9["9 BandEmitter"]
  end
  N3 --> N4
  N6 --> N7
  classDef core fill:#fde9f2,stroke:#db2777,color:#831843
  classDef pricing fill:#e8f1fe,stroke:#2563eb,color:#1e3a8a
  class N1,N2,N3,N4,N5,N6,N7,N8,N9 core
  class IN pricing
```

| # | Node | Input besides the ladder | What it does |
|---|---|---|---|
| 1 | **SpreadScaler** | Band spread scale *k* | `bid = mid − (mid − bid) × k`, `ask = mid + (ask − mid) × k`, per rung. |
| 2 | **BandSkew** | Desk band skew (bid/ask points) | Shifts one or both sides. Hedge skew is already inside the spot ladder; this is the desk's per-band adjustment only. |
| 3 | **InsideMarketFloor** | Reference half-spread per rung | Stops either side from moving inside the reference market half-spread after scaling and skew. |
| 4 | **WideningOverlay** | Desk widening per side and rung | Adds extra spread on each side. |
| 5 | **HalfSpreadBalancer** | Balance factor | Keeps one side's half-spread from exceeding the other side's by more than the factor. |
| 6 | **PullOverlay** | Desk emergency pull per side | Pulls one or both sides: the ladder stays visible but becomes indicative. |
| 7 | **AvailabilityDecay** | Recent fills on this band | Reduces available amount on a rung after fills; recovers over a configured half-life. |
| 8 | **TickAligner** | Tick size, precision | Rounds the full spread, rounds the bid, then `ask = round(bid + fullSpread)`, so the spread never shrinks through rounding. |
| 9 | **BandEmitter** | Liveness grace, duplicate window | Emits only if the upstream source is alive within its grace period and the ladder differs from the last one emitted inside the duplicate window. Otherwise marks the band indicative or skips. |

## 4. Distribution graph nodes

```mermaid
flowchart TB
  subgraph R1[" "]
    direction LR
    BL["band ladder"] --> C1["ChannelPairEntry"] --> C2["ProfileCutter"] --> C3["AmountInterpolator"]
  end
  subgraph R2[" "]
    direction LR
    C4["ForwardComposer<br/>(outright / swap only)"] --> C5["ChannelAvailabilityDecay"] --> C6["ChannelTickAligner"]
  end
  subgraph R3[" "]
    direction LR
    C7["SafetyGate"] --> C8["ClientLadderEmitter"]
  end
  C3 --> C4
  C6 --> C7
  classDef core fill:#fde9f2,stroke:#db2777,color:#831843
  classDef pricing fill:#e8f1fe,stroke:#2563eb,color:#1e3a8a
  class BL,C1,C2,C3,C5,C6,C7,C8 core
  class C4 pricing
```

| Node | What it does |
|---|---|
| **ChannelPairEntry** | Takes the band ladder this channel is mapped to. |
| **ProfileCutter** | Keeps only the rungs in the channel's **size-ladder profile** (e.g. 1m, 2m, 5m) and updates only the rungs that changed. |
| **AmountInterpolator** | Interpolates profile rungs into the exact amounts clients subscribed for (e.g. 250k, 310k, 990k, 1.2m) and keeps the set of live amounts. Forwards and swaps subscribe with their spot-equivalent amount. |
| **ForwardComposer** | For outrights: adds forward points (with tenor spread) to spot per leg. For swaps: builds near and far legs from the same spot and two tenor points. Reads `price.forward-points`. |
| **ChannelAvailabilityDecay** | Channel-level version of availability decay. |
| **ChannelTickAligner** | Re-applies tick alignment at channel precision. |
| **SafetyGate** | Final check on every rung: bid < ask, spread within min/max for the pair, distance from mid anchor within limit, ladder age within limit. Any failure makes the rung indicative and raises an alert. No client price bypasses this node. |
| **ClientLadderEmitter** | Respects the batch fence, then hands the ladder to quote handling. |

## 5. When graphs compute

| Channel kind | Rule |
|---|---|
| Streaming-only channels | Compute a pair only while at least one client subscribes to it. |
| RFQ-capable channels | Always compute every configured pair **up to the AmountInterpolator**, so an RFQ can be priced the moment it arrives. Nodes after the interpolator run only for live subscriptions. |

## 6. Subscription wiring

When a request subscribes (document 06), the pricing loop receives a **ladder subscription** event:

```mermaid
sequenceDiagram
  participant RI as Request intake
  participant LSR as LadderSubscriptionRouter
  participant REG as SubscriptionRegistry
  participant QDC as DispatchContextManager
  participant DG as DistributionGraph
  participant BR as BandRouter
  RI->>LSR: subscribe(request, channel, instrument, amount)
  LSR->>LSR: permission + amount checks
  LSR->>REG: record subscription (status = live)
  LSR->>QDC: create dispatch context for request
  LSR->>DG: add amount to AmountInterpolator
  LSR->>BR: amount request (first for pair binds band to source)
  BR->>DG: immediate re-price of current ladder
  Note over BR,DG: RFQs need a price at once, not on the next tick
```

Unsubscribe is the reverse: the router finds the existing subscription, removes the amount and dispatch context, and publishes the change.

## 7. Inputs that change the graph live

| Change | Source | Effect |
|---|---|---|
| Spread scale, band mapping, profile rungs | reference-config-service | Node parameters swapped at the next batch boundary. |
| Desk widening, band skew, pull | Desk controls state | Read by the node on each tick (no rewiring). |
| Tick size / precision | reference-config-service | TickAligner and ChannelTickAligner parameters swapped. |
| New channel or pair | reference-config-service | Graph built off-loop, then swapped in at a batch boundary. |

## 8. Performance targets (to confirm)

| Measure | Target |
|---|---|
| Spot ladder in → client ladder out, one pair, 20 channels | p99 < 25 µs on the pricing host |
| Allocation on the pricing loop | Zero in steady state |
| Ladders kept per pair | Latest per band and per channel only; history goes to the audit stream |
