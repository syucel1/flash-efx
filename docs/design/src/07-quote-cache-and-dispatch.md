# 07 · Quote Handling, Quote Ring Cache and Dispatch

> market-making-core/quote-engine

## 1. Summary

A client ladder becomes a **quote** in four steps: classify (RFQ or stream), stamp a **quote key**, store it in the **quote ring cache** so deals can find it, and **dispatch** it as one **bulk quote** per request through the outbound pre-trade guards to the gateway.

## 2. Quote handling flow

```mermaid
flowchart TB
  CL["ClientLadderEmitter"] --> FI["FlowClassifier<br/>(looks up request ledger)"]
  FI -- RFQ --> RQ["RfqQuoteBuilder"]
  FI -- stream --> SQ["StreamQuoteBuilder"]
  RQ --> OM{"origin = dealer?"}
  OM -- yes --> DH["DealerHandoff<br/>(document 06)"]
  OM -- no --> POP["fill quote fields<br/>from ladder + request<br/>stamp quote key"]
  POP --> IND{"indicative?"}
  IND -- yes --> DH
  IND -- no --> RG1["Outbound guards (RFQ):<br/>message count · amount · price vs mid"]
  SQ --> POP2["fill + stamp quote key"]
  POP2 --> RG2["Outbound guards (stream):<br/>amount · price vs mid"]
  RG1 & RG2 --> RC["QuoteRingCache.add"]
  RC --> DC["DispatchContext"]
  DC --> BQ["BulkQuoteDispatcher"]
  classDef core fill:#fde9f2,stroke:#db2777,color:#831843
  classDef human fill:#e6fbf7,stroke:#0d9488,color:#134e4a
  class CL,FI,RQ,SQ,POP,IND,RG1,POP2,RG2,RC,DC,BQ core
  class OM,DH human
```

An indicative RFQ quote is never sent to the client as a first answer; it hands the request to a dealer instead.

## 3. Quote keys

Every quote cut from the same ladder shares the ladder part of the key; the subscription suffix tells quotes apart when one request has several subscriptions (for example a swap).

```
Q  07  00A3  K9F21Z . 1C
|  |   |     |        |
|  |   |     |        +-- subscription id, base36
|  |   |     +----------- ladder sequence, base36 (one per pricing tick)
|  |   +----------------- channel id, base36
|  +--------------------- node id
+------------------------ quote marker
```

| Example | Meaning |
|---|---|
| `Q0700A3K9F21Z.1C` | Tick `K9F21Z`, subscription `1C` |
| `Q0700A3K9F21Z.1D` | Same tick, second subscription of the same swap |
| `Q0700A3K9F220.1C` | Next tick, first subscription again |

The outbound message carries the quote key as the client-visible quote id; the request's client id and the subscription stream key travel as attributes.

## 4. Quote ring cache

```mermaid
flowchart TB
  QRC["QuoteRingCache<br/>API: add · latest · findByKey ·<br/>findForLimit · expire · successorOf"] --> CH["map: channel → ChannelQuotes"]
  CH --> IN["map: instrument → QuoteRing"]
  IN --> RING(("QuoteRing<br/>fixed 1024 slots"))
  IN --> BS["index: amount → slots<br/>(per size-ladder profile)"]
  RING --> E["QuoteEntry"]
  E --> F["client ladder ref · bid/ask available ·<br/>time-to-live · dirty flag ·<br/>previous / successor links"]
  classDef core fill:#fde9f2,stroke:#db2777,color:#831843
  class QRC,CH,IN,RING,BS,E,F core
```

* One **QuoteRing** per channel and instrument, created when the first quote is added.
* Slot index = `(cursor++) & 1023`. The ring overwrites the oldest entry; nothing is allocated after warm-up.
* Each entry links to the previous and successor quote for the same subscription, so the deal engine can find a newer quote at the same price (successor replacement, document 08).
* **findForLimit** walks back from the latest quote to find the newest quote at or better than a limit price.
* **expire** marks every quote for a request as expired (used when an RFQ deal is accepted or the request ends).
* Single writer: the pricing loop. The deal engine reads through a snapshot-safe accessor (sequence check on read).

## 5. Bulk quote dispatch

```mermaid
flowchart TB
  DCM["DispatchContextManager<br/>finds context by channel, instrument, request"] --> CTX["DispatchContext<br/>fills bulk quote fields"]
  CTX --> CK{"best bid and<br/>best ask present?"}
  CK -- no --> CAN["Cancel bulk quote<br/>(client quote cancel)"]
  CK -- yes --> CR{"bid crosses ask?"}
  CR -- yes --> CAN
  CR -- no --> PL["DispatchContext.place"]
  PL --> OUT["OutboundQuoteService"]
  OUT --> PT["Outbound pre-trade guards:<br/>message rate · open quotes ·<br/>net amount rate"]
  PT --> OC["OutboundQuoteCache<br/>(last bulk quote per request)"]
  OC --> FAN["QuoteFanout"]
  FAN --> G1["fix-client-gateway"]
  FAN --> G2["client-portal-gateway"]
  FAN --> G3["venue-api-gateway"]
  classDef core fill:#fde9f2,stroke:#db2777,color:#831843
  classDef gateway fill:#fff4e0,stroke:#d97706,color:#78350f
  classDef warn fill:#fef2f2,stroke:#dc2626,color:#7f1d1d
  class DCM,CTX,CK,CR,PL,OUT,PT,OC,FAN core
  class G1,G2,G3 gateway
  class CAN warn
```

| Product | Quotes in one bulk quote |
|---|---|
| Spot | 2 (bid and offer at the requested amount) |
| Outright | 6 (spot, points and all-in per side) |
| Swap | up to 10 (near and far legs, points, all-in per side) |

## 6. Outbound guards

| Guard | Applies to | Check |
|---|---|---|
| Message count | RFQ | Quotes sent for this request within limits per window. |
| Amount | RFQ, stream | Quoted amount within channel and client limits. |
| Price vs mid | RFQ, stream | Every quoted price within the configured distance from the mid anchor. |
| Message rate | All outbound | Outbound messages per second per session within limit. |
| Open quotes | All outbound | Number of live quotes per session within limit. |
| Net amount rate | All outbound | Net quoted amount per period within limit. |

A failed guard suppresses that bulk quote, raises an alert, and, if it persists, cancels the request.
