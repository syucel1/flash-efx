---
title: "09 · Dealer Intervention — Service and Console"
subtitle: "dealer-intervention-service · dealer-intervention-console"
---

# 1. Summary

When a request needs a human (document 06, section 4), the quote engine publishes a **ticket**. `dealer-intervention-service` offers it to the dealers on the **desk roster** for that pair and product, relays each dealer action back to the core, and keeps the console in sync. The console lets a dealer **claim**, **price**, **pass**, **withdraw** and **confirm** tickets, and shows the live **RFQ watch** and deal blotter.

# 2. Components

```mermaid
flowchart LR
  QE["<b>quote-engine</b><br/>TicketBuilder · TicketRegistry<br/>DealerEventProcessor"]
  DIS["<b>dealer-intervention-service</b><br/>TicketInbox → DeskRoster → TicketOffer<br/>ConsoleSessionHub · DealerActionHandler"]
  UI["<b>dealer-intervention-console</b><br/>ticket list · pricing ticket<br/>RFQ watch · deal blotter"]
  DE["<b>deal-engine</b>"]
  RC["<b>reference-config-service</b>"]
  QE -->|ticket| DIS
  DIS -->|"dealer prices<br/>(low-latency stream)"| QE
  DIS -->|"dealer state events"| QE
  DIS <-->|"offers / actions<br/>(WebSocket)"| UI
  QE -->|"confirm / decline"| DE
  RC -->|desk roster| DIS
```

* **DeskRoster** returns the dealers covering a pair, product and region in priority order (e.g. EUR/USD spot: dealer 1, 2, 3). It is reference data maintained in `reference-config-console`.
* Dealer prices go on a separate low-latency stream; all other dealer actions are state events. Both are processed by the **DealerEventProcessor** in the quote engine, per product.

# 3. Ticket lifecycle

```mermaid
stateDiagram-v2
  [*] --> Offered: ticket published
  Offered --> Claimed: dealer claims
  Offered --> Passed: no dealer logged in / dealer passes
  Claimed --> Priced: dealer sends price
  Priced --> Priced: dealer re-prices
  Priced --> Accepted: client accepts
  Priced --> Withdrawn: dealer withdraws or pulls price
  Priced --> ClientCancelled: client cancels
  Claimed --> ClientCancelled: client cancels
  Accepted --> Confirmed: dealer confirms
  Accepted --> Declined: dealer declines
  Passed --> [*]
  Withdrawn --> [*]
  ClientCancelled --> [*]
  Confirmed --> [*]
  Declined --> [*]
```

# 4. Message flows

## 4.1 Priced and accepted

```mermaid
sequenceDiagram
  participant MM as market-making-core
  participant DIS as dealer-intervention-service
  participant UI as dealer console
  MM->>DIS: Ticket
  DIS->>UI: TicketOffered (+ live updates)
  UI->>DIS: Claim
  DIS->>MM: DealerEvent(CLAIMED) - dealer set on request
  UI->>DIS: Price
  DIS->>MM: DealerPrice - quote to client
  MM->>DIS: ClientAccepted
  DIS->>UI: AcceptPending
  UI->>DIS: Confirm
  DIS->>MM: DealerEvent(CONFIRMED) - deal-engine finishes vetting
  DIS->>UI: TicketClosed
```

## 4.2 Passed (no dealer, or dealer passes)

```mermaid
sequenceDiagram
  participant MM as market-making-core
  participant DIS as dealer-intervention-service
  participant UI as dealer console
  MM->>DIS: Ticket
  DIS->>UI: TicketOffered
  Note over DIS,UI: no dealer logged in for roster, or dealer presses Pass
  UI->>DIS: Pass
  DIS->>MM: DealerEvent(PASSED)
  MM->>MM: reject request, cancel to client
  DIS->>UI: TicketClosed
```

## 4.3 Client cancels

```mermaid
sequenceDiagram
  participant MM as market-making-core
  participant DIS as dealer-intervention-service
  participant UI as dealer console
  MM->>DIS: Ticket
  UI->>DIS: Claim
  DIS->>MM: DealerEvent(CLAIMED)
  UI->>DIS: Price
  DIS->>MM: DealerPrice
  MM->>DIS: ClientCancelled
  DIS->>UI: TicketCancelled
```

## 4.4 Dealer withdraws price

```mermaid
sequenceDiagram
  participant MM as market-making-core
  participant DIS as dealer-intervention-service
  participant UI as dealer console
  MM->>DIS: Ticket
  UI->>DIS: Claim
  DIS->>MM: DealerEvent(CLAIMED)
  UI->>DIS: Price
  DIS->>MM: DealerPrice
  UI->>DIS: Withdraw
  DIS->>MM: DealerEvent(WITHDRAWN)
  MM->>MM: cancel quote to client
  DIS->>UI: TicketClosed
```

# 5. Core-side handling of dealer events

```mermaid
flowchart TB
  IN["intervention.dealer-event"] --> DEP["DealerEventProcessor<br/>(spot / outright / swap)"]
  DEP --> K{"event"}
  K -- CLAIMED --> C1["set dealer on request"]
  K -- "PRICE" --> C2["DealerLadderHandler<br/>builds client ladder from dealer price"]
  C2 --> PS{"passed?"}
  PS -- yes --> RJ["reject request"]
  PS -- no --> QH["quote handling<br/>(document 07)"]
  K -- "CONFIRMED / DECLINED" --> C3["dispatch to deal-engine lane<br/>(external event)"]
  K -- "WITHDRAWN / PASSED" --> C4["cancel quote, tear down"]
```

# 6. Console screens

| Screen | Purpose |
|---|---|
| Ticket list | Tickets offered to this dealer, with pair, side, amount, client tier, timer since arrival. |
| Pricing ticket | Pre-filled with the current auto ladder and spread hints; dealer types price, sends, re-prices, withdraws; confirm/decline on client accept. |
| RFQ watch | Every in-flight RFQ (auto and dealer) with state: opened, priced, declined, client passed, expired, filled. |
| Deal blotter | Completed requests and deals, with all price fields and reject reasons. |

# 7. Timers and rules

| Timer | Default | Effect |
|---|---|---|
| Offer timeout | 10 s (to confirm) | Unclaimed ticket is passed. |
| Price validity | Per channel | Dealer price expires; quote cancelled to client. |
| Confirm timeout | 5 s (to confirm) | Unconfirmed accept is declined. |
