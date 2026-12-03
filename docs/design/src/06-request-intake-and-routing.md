# 06 · Quote Request Intake and Routing

> market-making-core/quote-engine

## 1. Summary

Every client quote request — RFQ or stream, spot, outright or swap — goes through the same intake path. Intake validates and enriches it, checks the pricing switches, applies admission rules, and then **routes** it either to **auto pricing** (a ladder subscription) or to **dealer intervention** (a ticket). Unsubscribes and cancels take the reverse path.

## 2. Intake flow

```mermaid
flowchart TB
  GW["Gateway inbound"] --> RI["RequestIntake"]
  RI --> SUB{"subscribe?"}
  SUB -- no --> TD["RequestTeardown"]
  SUB -- yes --> RW["publish to RFQ watch<br/>(RFQ only)"]
  RW --> VET["RequestVetter"]
  VET --> SW["PricingSwitchCheck"]
  SW --> TO["ValiditySetter"]
  TO --> K{"RFQ?"}
  K -- yes --> RA["RfqAdmission"]
  K -- no --> SA["StreamAdmission"]
  RA -- fail --> REJ["Reject"]
  SA -- fail --> REJ
  RA -- pass --> RD["RouteDecider"]
  SA -- pass --> AQ["AutoQuoteSession"]
  RD -- auto --> AQ
  RD -- dealer --> DI["DealerHandoff"]
  AQ --> LSR["LadderSubscriptionRouter<br/>(document 05)"]
  classDef core fill:#fde9f2,stroke:#db2777,color:#831843
  classDef gateway fill:#fff4e0,stroke:#d97706,color:#78350f
  classDef human fill:#e6fbf7,stroke:#0d9488,color:#134e4a
  classDef warn fill:#fef2f2,stroke:#dc2626,color:#7f1d1d
  class RI,SUB,TD,VET,SW,TO,K,RA,SA,RD,AQ,LSR core
  class GW gateway
  class RW,DI human
  class REJ warn
```

| Step | Checks / actions |
|---|---|
| **RequestIntake** | Converts the gateway event into a `QuoteRequest`, assigns the request key, stores it in the **request ledger**. |
| **RequestVetter** | Instrument, currencies, amounts, product, channel, account, allocations and value dates are valid; client is permissioned for pricing and for RFQ or streaming; the product is set up for this channel; the size-ladder profile has rungs for the pair. Populates allocations. |
| **PricingSwitchCheck** | Engine, channel and pair switches are not OFF. (A pair switched to MANUAL is allowed here and forces dealer routing later.) |
| **ValiditySetter** | Streams have no timeout. RFQs get a response window (default 2 minutes, configurable per channel). |
| **RfqAdmission** | Enough credit is available for the requested amounts (see 3.2). |
| **StreamAdmission** | Streams cannot be diverted to a dealer, so they must fit automatic limits: max deal size from the acceptance profile and trade limit from the exposure profile. |
| **RouteDecider** | Decides auto or dealer (section 4). |
| **AutoQuoteSession** | Adds the request to the ledger as auto, starts the ladder subscription for its amount. |
| **DealerHandoff** | Starts dealer intervention (section 5). |

## 3. Admission rules

### 3.1 Size and exposure (all requests)

| Product | Max deal size (USD equivalent) | Exposure profile check |
|---|---|---|
| Spot | Spot acceptance profile max size | Base amount < spot limit |
| Outright | Forward acceptance profile max size | Spot-equivalent < spot limit; forward amount < forward limit |
| Swap | Forward acceptance profile max size, near and far legs | Spot-equivalent < spot limit; near amount < near-tenor limit; far amount < far-tenor limit |

For RFQs a breach does not reject: it routes the request to a dealer. For streams a breach rejects.

### 3.2 Credit (RFQ)

| Product | Credit reserved against |
|---|---|
| Spot / outright | Buy of the base amount |
| Swap | Buy of the near-leg base amount **and** sell of the far-leg base amount |

## 4. Route decision

An RFQ goes to a **dealer** if any of these is true; otherwise it is **auto**:

1. The client asked for a dealer price (request type).
2. The pair is switched to MANUAL.
3. The amount breaches the max deal size (USD) in the acceptance profile.
4. The amount breaches the client's exposure profile trade limit.
5. The size-ladder profile has no rungs for the pair.
6. The amount is above the largest rung in the profile.

A per-pair **auto-only threshold** decides what happens to small requests when the pair is in MANUAL: below the threshold the request is still auto-priced; otherwise it is handed to dealers (rules to be confirmed with the desk, open question Q-06-1).

## 5. Dealer hand-off with auto fallback

The desk wants a client to get a price fast even when the request is routed to a dealer. So a dealer-routed RFQ **first tries auto**, and goes to a dealer only if auto cannot produce a tradable price within a short **hand-off window** (default 2 s).

```mermaid
flowchart TB
  S["Dealer-routed RFQ"] --> A["Start auto subscription<br/>+ hand-off timer"]
  A --> T{"auto produced a<br/>tradable quote?"}
  T -- "yes, before timer" --> L["Keep auto; log and exit"]
  T -- "no / indicative /<br/>timer expired" --> Q{"quote already<br/>sent to client?"}
  Q -- yes --> U["Unsubscribe auto"]
  Q -- "no (first quote<br/>would be indicative)" --> TH{"auto-only threshold<br/>breached?"}
  TH -- yes --> U
  TH -- no --> IP{"initial prices<br/>available?"}
  IP -- no --> U
  IP -- yes --> SW["Stop auto silently<br/>(no cancel to client)"]
  SW --> MB["TicketBuilder<br/>(pre-fills ticket from<br/>current ladder)"]
  MB --> RO["DeskRoster lookup<br/>(pair, product, region)"]
  RO --> PUB["publish ticket on<br/>intervention.ticket"]
  classDef core fill:#fde9f2,stroke:#db2777,color:#831843
  classDef human fill:#e6fbf7,stroke:#0d9488,color:#134e4a
  classDef warn fill:#fef2f2,stroke:#dc2626,color:#7f1d1d
  class A,T,L,Q,TH,IP core
  class S,MB,RO,PUB human
  class U,SW warn
```

* **Stop auto silently** means the auto subscription is removed without sending a cancel to the client; the client simply waits for the dealer price.
* The ticket is stored in the **ticket registry** in the quote engine so dealer events can be matched back to the request.
* Document 09 covers what happens after the ticket is published.

## 6. Client RFQ message flow (FIX view)

```mermaid
sequenceDiagram
  participant C as Client
  participant G as Gateway
  participant Q as quote-engine
  participant W as RFQ watch (dealer console)
  C->>G: QuoteRequest (R)
  G->>Q: request
  Q->>W: request opened (in-flight)
  alt admission fails
    Q->>G: reject
    G->>C: QuoteRequestReject (AG)
    Q->>W: state = declined, reason
  else priced
    Q->>G: quote
    G->>C: Quote (S) - repeated on each ladder change
    alt client trades
      C->>G: QuoteResponse (AJ, hit/lift)
      G->>Q: order on quote key (to deal-engine)
      Q->>G: fill
      G->>C: ExecutionReport (8)
      Q->>W: state = filled, all price fields
    else client passes
      C->>G: QuoteResponse (AJ, pass)
      Q->>W: state = client passed
    else response window expires
      Q->>G: cancel
      G->>C: QuoteCancel (Z)
      Q->>W: state = expired
    end
  end
```

The RFQ watch shows every live request with its state; when a request ends it moves from the in-flight view to the deal blotter.

## 7. Teardown

| Trigger | Action |
|---|---|
| Client unsubscribe / pass | Remove from request ledger, remove ladder subscription, close dispatch context, publish to RFQ watch. |
| Response window expiry | As above, plus send quote cancel to client. |
| Auto session | `AutoQuoteSession` removes the ladder subscription and fires an internal unsubscribe event. |
| Dealer session | `DealerSession` removes the ticket, tells `dealer-intervention-service`, publishes to RFQ watch. |
| Deal accepted on an RFQ | The deal engine publishes a request-close event; the request is torn down the same way. |
