# 11 · Deal Capture Service

> deal-capture-service

## 1. Summary

`deal-capture-service` receives every accepted deal from the deal engine, makes it durable, enriches it, builds the **deal document**, and hands it to settlement through a durable queue. It also publishes the **deal stream** that the hedging repository and the UIs subscribe to. Settlement itself is out of scope.

## 2. Flow

```mermaid
flowchart LR
  DE["deal-engine<br/>deal.accepted"] --> IN["DealInbox<br/>dedupe by deal key"]
  IN --> J["DealJournal<br/>(durable write first)"]
  J --> EN["DealEnricher<br/>value dates · book · settlement<br/>instructions · allocations"]
  EN --> DOC["DealDocumentBuilder<br/>(XML)"]
  DOC --> VAL["SchemaValidator"]
  VAL --> HO["settlement hand-off queue<br/>(durable, retained)"]
  EN --> DS["deal stream<br/>(hedging repo, UIs)"]
  VAL -- invalid --> EX["Exception queue + alert"]
  classDef ext fill:#f8fafc,stroke:#94a3b8,color:#334155
  classDef post fill:#e9fbef,stroke:#16a34a,color:#14532d
  classDef warn fill:#fef2f2,stroke:#dc2626,color:#7f1d1d
  class DS ext
  class DE,IN,J,EN,DOC,VAL,HO post
  class EX warn
```

## 3. Guarantees

| Guarantee | How |
|---|---|
| No deal lost | Journal write before acknowledging to the deal engine; deal engine retries until acknowledged. |
| No deal duplicated | Deal key is the idempotency key in inbox and hand-off. |
| Ordered per account | Single writer per account partition. |
| Replayable | Hand-off queue retains N days; settlement can rewind to a position. |
| Amendments | Out of scope for phase 1; deals are immutable. Corrections are new documents with a reference. |

## 4. Deal document (outline)

| Section | Fields |
|---|---|
| Header | deal key, trade date, execution time (nanos), version |
| Parties | client account, legal entity, allocations |
| Product | spot / outright / swap / NDF, pair, dealt currency, side |
| Legs | value date, dealt and contra amounts, all-in rate, spot rate, forward points |
| Pricing | channel, band, quote key, mid anchor, client spread |
| Execution | route (auto / dealer), dealer id if any, hold time applied |
| Settlement | settlement instructions reference |

The exact schema is agreed with the settlement team (open question Q-11-1).
