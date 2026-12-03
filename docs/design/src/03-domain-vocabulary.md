---
title: "03 · Domain Vocabulary and Shared Model"
subtitle: "turing-efx design phase"
---

# 1. Why a vocabulary

Every component, class and message in turing-efx uses the terms below. One word means one thing. New terms are added here first, then used in code.

# 2. Pricing terms

| Term | Meaning |
|---|---|
| **Core ladder** | Upstream two-way price per size rung for one pair, produced by the quant repository. Input only. |
| **Spot ladder** | Core ladder after desk controls and hedge skews in `spot-rate-composer`. Input to the core. |
| **Rung** | One size level of a ladder: size, bid, ask, available amounts, tradable flag. |
| **Price ladder** | A two-way price at several rungs (e.g. 1m, 2m, 5m, 10m). The unit that flows through pricing. |
| **Band** | A named pricing variant of a pair, e.g. a tighter band for direct clients and a wider band for venues. A band defines its source ladder, spread scale and controls. |
| **Band graph** | The per-pair set of pricing nodes that turns the spot ladder into one ladder per band. |
| **Channel** | A distribution route to a group of clients (one gateway session group, one venue, the portal). |
| **Size-ladder profile** | The rungs a channel is priced at for a pair, plus pair-level limits. |
| **Distribution graph** | The per-channel, per-pair set of nodes that turns a band ladder into the client ladder for that channel. |
| **Client ladder** | Final ladder for one channel and pair, after the safety gate. What clients see. |
| **Safety gate** | The last node before any price leaves: crossed, stale, off-market and spread checks, then tick alignment. |
| **Mid anchor** | The unbiased mid carried from the spot ladder, used by limits and deal checks. |
| **Forward points** | Points per tenor from `forward-curve-engine`, added to spot for outrights and swaps. |
| **Indicative** | A ladder or rung that may be shown but not dealt on. |

# 3. Request and quote terms

| Term | Meaning |
|---|---|
| **Quote request** | A client asks for a price: RFQ (single response window) or stream (continuous). |
| **Request ledger** | Store of live quote requests, keyed by client request id and internal request key. |
| **Route decision** | Auto pricing or dealer intervention, decided per request. |
| **Ladder subscription** | A request's live attachment to the distribution graph for its pair, channel and amount. |
| **Quote** | One published client price with a **quote key**, a validity time and a link to its ladder. |
| **Quote ring cache** | Per channel and instrument, a fixed-size ring of recent quotes used to look up the quote a deal refers to. |
| **Bulk quote** | One outbound message carrying all quotes for a request (spot: 2 sides; forwards and swaps: more legs). |
| **Ticket** | A quote request handed to dealers through `dealer-intervention-service`. |
| **Desk roster** | Which dealers cover which pair, product and region, in priority order. |

# 4. Deal terms

| Term | Meaning |
|---|---|
| **Order** | A client instruction to deal: on a quote key, at a limit, or at market. |
| **Vetting pipeline** | Ordered rules a deal passes before acceptance. |
| **Vetting lane** | A single-threaded ring buffer that runs the pipeline. Several lanes run in parallel; a client sticks to one lane while it has a deal in flight. |
| **Hold window** | The bounded wait (streaming only) before post-hold checks run. Configured per client. |
| **Acceptance profile** | Per client and product: max deal size, tolerance to mid, hold window, throttle. |
| **Exposure profile** | Per client: spot, forward and tenor limits used in admission and vetting. |
| **Flow limit** | Cap on net flow per region and instrument over a period. |
| **Deal** | An accepted order with all price components, ready for capture. |
| **Deal document** | The serialised deal (XML) handed to settlement. |

# 5. Shared model (`common/domain`)

```mermaid
classDiagram
  class CurrencyPair { base; term; pipPrecision; tickSize }
  class Instrument { pair; product: SPOT|OUTRIGHT|SWAP|NDF; nearTenor; farTenor }
  class Rung { size; bid; ask; bidAvail; askAvail; tradable }
  class PriceLadder { pair; band; mid; rungs[]; seq; sourceTimeNanos; indicative }
  class ClientLadder { channel; instrument; rungs[]; quoteKey; validUntilNanos }
  class QuoteRequest { requestKey; clientRequestId; account; channel; instrument; amounts; kind: RFQ|STREAM; route }
  class Quote { quoteKey; requestKey; side legs; prices; validUntil }
  class Order { orderKey; account; quoteKey?; type: QUOTED|LIMIT|MARKET; side; amount; limitPrice? }
  class Deal { dealKey; order; legs; allInRates; spotRate; forwardPoints; acceptedAt }
  PriceLadder "1" o-- "*" Rung
  ClientLadder "1" o-- "*" Rung
  Instrument --> CurrencyPair
  QuoteRequest --> Instrument
  Quote --> QuoteRequest
  Order --> Quote
  Deal --> Order
```

All model types are flyweights over off-heap buffers on the hot path, with a separate plain-object form for UIs and tests.

# 6. Keys and identifiers

turing-efx generates its own identifiers; client identifiers are kept as attributes only.

| Key | Format | Example | Notes |
|---|---|---|---|
| Request key | `R` + node(2) + base36(epoch-ms × 1000 + seq) | `R07K3J9QX2A1` | Unique per node per day without coordination. |
| Quote key | `Q` + node(2) + channel(4, base36) + base36(ladder seq) + `.` + base36(subscription) | `Q0700A3K9F21Z.1C` | Ladder seq shared by every quote cut from the same ladder; suffix identifies the subscription (a swap with two subscriptions gets two suffixes). |
| Order key | `O` + node(2) + base36(seq) | `O0712FZ0` | Assigned at intake. |
| Deal key | `D` + trade date(yyMMdd) + node(2) + base36(seq) | `D2612030701AB` | Stable through capture and settlement. |

Node ids come from configuration; sequences are journalled so keys survive restarts.
