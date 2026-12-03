# 08 · Deal Engine — Order Intake and Vetting Pipeline

> market-making-core/deal-engine

## 1. Summary

The deal engine receives client orders, finds the quote they trade on, and runs a **vetting pipeline** on one of several single-threaded **vetting lanes**. Streaming orders may wait in a **hold window** before post-hold rules run; RFQ orders do not. Accepted deals go to `deal-capture-service`; rejects release credit and tell the client why.

![Deal path through the deal engine](../diagrams/deal-path-light.svg)

## 2. Order intake

```mermaid
flowchart TB
  GW["Gateway inbound"] --> CV["InboundOrderTranslator<br/>(per message type)"]
  CV --> OI["OrderIntake<br/>assigns order key, builds execution report"]
  OI --> T{"order type"}
  T -- "quoted (on quote key)" --> Q1["QuoteRingCache.findByKey"]
  T -- limit --> Q2["QuoteRingCache.findForLimit<br/>(newest quote at or better than limit)"]
  T -- market --> Q3["QuoteRingCache.latest"]
  Q1 & Q2 & Q3 --> POP["Fill execution report<br/>from cached quote"]
  POP --> VAL["NewOrderValidator"]
  OI --> PN["Send PENDING_NEW"]
  VAL --> VF["VettingFacade"]
  classDef core fill:#fde9f2,stroke:#db2777,color:#831843
  classDef gateway fill:#fff4e0,stroke:#d97706,color:#78350f
  classDef warn fill:#fef2f2,stroke:#dc2626,color:#7f1d1d
  class OI,T,Q1,Q2,Q3,POP,VAL,VF core
  class GW,CV gateway
  class PN warn
```

* All price components of the execution report come from the **tradable** prices in the cached quote. If the cached quote was indicative, prices are set to an invalid marker and the order will be rejected by the pipeline.
* **PENDING_NEW** goes to the client as soon as the order is taken.

## 3. Vetting lanes

```mermaid
flowchart TB
  VF["VettingFacade<br/>validates, builds VettingRequest"] --> DSP["LaneDispatcher"]
  DSP --> AFF["AccountAffinity<br/>account → lane, in-flight deals"]
  DSP --> L1(("lane 0<br/>ring buffer"))
  DSP --> L2(("lane 1"))
  DSP --> L3(("lane 2"))
  DSP --> L4(("lane 3"))
  L1 & L2 & L3 & L4 --> P["LaneProcessor<br/>(one thread per lane)"]
  P --> RS["Rule sets:<br/>RFQ auto · RFQ dealer ·<br/>streaming · streaming market"]
  classDef core fill:#fde9f2,stroke:#db2777,color:#831843
  class VF,DSP,AFF,L1,L2,L3,L4,P,RS core
```

* **Lane choice.** If the account already has a deal in flight, use its lane (keeps a client's deals in order). Otherwise use the lane with the most free capacity.
* **Lane thread.** Publishes are followed by waking the lane thread. Each lane processor owns its ring buffer and its in-flight deals; no locks.
* Default 4 lanes; configurable.

## 4. Lane processor loop

```mermaid
flowchart TB
  N["woken"] --> A["take next VettingRequest"]
  A --> PRE["run pre-hold rules<br/>(rule set by order kind)"]
  PRE --> R{"rejected?"}
  R -- yes --> POST["run post-acceptance rules<br/>(reject path)"]
  R -- no --> S{"streaming?"}
  S -- yes --> HOLD["register in hold window"]
  S -- "no (RFQ)" --> AU{"auto RFQ?"}
  AU -- yes --> POSTA["run post-acceptance rules"]
  AU -- "no (dealer RFQ)" --> EXT["register awaiting<br/>dealer confirmation"]
  N --> HC["check hold window:<br/>deals whose hold time expired"]
  HC --> PH["run post-hold rules"] --> POSTB["run post-acceptance rules"]
  N --> EC["check external events<br/>(dealer confirm / cancel)"]
  EC --> ER["run external-event rules"] --> CB["dealer callback"] --> POSTB
  POST & POSTA & POSTB --> FIN["finish"]
  classDef core fill:#fde9f2,stroke:#db2777,color:#831843
  classDef human fill:#e6fbf7,stroke:#0d9488,color:#134e4a
  classDef warn fill:#fef2f2,stroke:#dc2626,color:#7f1d1d
  class N,A,PRE,S,HOLD,AU,POSTA,HC,PH,POSTB,ER,FIN core
  class EXT,EC,CB human
  class R,POST warn
```

## 5. Pre-hold rules

Run in this order. Each returns PASS, FAIL (with reason) or CONTINUE.

| # | Rule | Check |
|---|---|---|
| 1 | **PricingSwitchRule** | Engine, channel and pair are not in MANUAL or OFF (auto flows only). |
| 2 | **CaptureHitQuote** | Puts the hit spot quote (and forward quote for outrights and swaps) into the vetting context. |
| 3 | **CaptureAllocations** | Puts allocation details into the context. |
| 4 | **EntitlementRule** | Client is enabled for this order and product type (e.g. a swap RFQ needs forward and RFQ enablement). |
| 5 | **CaptureLatestQuote** | Puts the latest spot (and forward) quote for the subscription into the context. |
| 6 | **CaptureUsdNotional** | Converts order amounts to USD for limit checks. |
| 7 | **ClientThrottleRule** | Number of deals and deal size within the client's throttle profile. |
| 8 | **SuccessorQuoteRule** | No newer quote → pass. Newer quote within the replace window → pass. Otherwise try to find a newer quote at the same price; found → pass, not found → fail. |
| 9 | **CreditRecheckRule** | Re-checks credit at deal time; both legs for swaps. |
| 10 | **FlowLimitRule** | Spot and outrights only. Resolves the limit from most to least specific: (region, instrument) → (region, any) → (all regions, instrument) → (all regions, any). Passes if `currentFlow + amount < limit`. |
| 11 | **MidDistanceRule** | Takes the tolerance from the acceptance profile; deal price must be within tolerance of the latest quote's mid, measured on the spot-equivalent amount. |
| 12 | **QuoteExpiryRule** | Rejects if the hit quote has expired. Then expires all quotes for the request so nobody can trade on them again. |
| 13 | **ResultRule** | Auto RFQ: returns ACCEPT and goes straight to post-acceptance (no hold window). Streaming: returns CONTINUE into the hold window. |

## 6. Hold window (streaming only)

* Hold time comes from the client's acceptance profile and is disclosed to the client.
* The lane checks registered deals on every loop; when a deal's hold time has passed, **post-hold rules** run: price check against the current ladder within the client's tolerance, then a final validity check.
* The engine does not use the information in a pending order to change prices or trade while the deal is in the hold window.
* Hold time and the reason for every reject are written to the audit stream.

## 7. Post-acceptance rules

```mermaid
flowchart TB
  ND["NewDealBuilder<br/>(spot / outright / swap)<br/>prices and points from hit quote"] --> AR["AcceptTask"]
  AR --> COV{"covering dealer<br/>for instrument?"}
  COV --> LIM{"exposure still<br/>within limits?"}
  LIM -- ok --> SUB["submit to deal-capture-service"]
  SUB --> ACK["publish accept → client FILL"]
  LIM -- breach --> RJ["RejectTask"]
  COV -- none --> RJ
  RJ --> R1["client reject with reason"]
  RJ --> R2["release reserved credit"]
  RJ --> R3["internal reports:<br/>PENDING_NEW · NEW · REJECT"]
  ACK --> AUD["AuditCommit"]
  R1 --> AUD
  AUD --> RC["RfqCloseRule<br/>(publish request-close)"]
  RC --> QE["quote-engine: tear down request"]
  classDef core fill:#fde9f2,stroke:#db2777,color:#831843
  classDef human fill:#e6fbf7,stroke:#0d9488,color:#134e4a
  classDef msg fill:#eef0ff,stroke:#4f46e5,color:#312e81
  classDef post fill:#e9fbef,stroke:#16a34a,color:#14532d
  classDef warn fill:#fef2f2,stroke:#dc2626,color:#7f1d1d
  class ND,AR,LIM,ACK,R2,RC,QE core
  class COV human
  class AUD msg
  class SUB post
  class RJ,R1,R3 warn
```

| Step | Detail |
|---|---|
| **NewDealBuilder** | Builds the deal for the product, taking all prices and points from the hit quote in the context. |
| **AcceptTask** | Confirms a covering dealer exists for the instrument and type (e.g. a short-dated swap dealer for that pair) and that exposure limits still hold. Submits to deal capture and publishes the accept. |
| **RejectTask** | Sends the client reject, releases credit reserved earlier, publishes internal execution reports for audit. |
| **AuditCommit** | Writes the full vetting context to the audit stream. |
| **RfqCloseRule** | For RFQs, publishes a request-close event; the quote engine tears the request down (document 06, section 7). |

## 8. Client messages

| Moment | Execution report status |
|---|---|
| Order taken | PENDING_NEW |
| Accepted | NEW then FILL |
| Rejected | REJECT with reason code |
