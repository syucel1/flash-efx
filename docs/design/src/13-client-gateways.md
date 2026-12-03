# 13 · Client Gateways

> fix-client-gateway · client-portal-gateway · venue-api-gateway

## 1. Summary

Three gateways connect clients to the market-making core. They share one design: **protocol adapter → translator → conduit**. Gateways hold session state only; they make no pricing or deal decisions.

```mermaid
flowchart LR
  EXT["external side"] --> AD["ProtocolAdapter"]
  AD --> TR["Translator<br/>external ⇄ internal model"]
  TR --> IN["gw.inbound.&lt;gateway&gt;"]
  OUT["gw.outbound.&lt;gateway&gt;"] --> TR
  TR --> AD
  AD --> EXT
  SM["SessionManager<br/>logon · heartbeat · sequence ·<br/>entitlement · throttle"] --- AD
  classDef gateway fill:#fff4e0,stroke:#d97706,color:#78350f
  class EXT,AD,TR,IN,OUT,SM gateway
```

## 2. The three gateways

| | fix-client-gateway | client-portal-gateway | venue-api-gateway |
|---|---|---|---|
| Who connects | Clients with direct FIX sessions | Users of the bank's own portal UI | Hosted venues and multi-dealer platforms |
| Protocol | FIX 4.4 (session + application) | WebSocket + JSON (or binary) behind the portal back end | Each venue's API (FIX dialect or vendor SDK) behind one adapter per venue |
| Flows | Streaming (market data request / snapshot), RFQ (quote request / quote / quote response), orders (new order single on quote, limit, market), execution reports | Same flows, user-level entitlements, UI-friendly conflation | Streaming and RFQ per venue rules; venue-specific last-look disclosures |
| Session state | Sequence numbers, resend store | User sessions, subscriptions | Venue sessions, venue quote ids ↔ quote keys |
| Conflation | None (every quote) | Per user, configurable | Per venue limits |

## 3. FIX mapping (core subset)

| Flow | Inbound | Outbound |
|---|---|---|
| Stream subscribe | MarketDataRequest (V) | MarketDataSnapshot (W) / bulk quote (MsgType i) |
| RFQ | QuoteRequest (R) | Quote (S), QuoteRequestReject (AG), QuoteCancel (Z) |
| RFQ response | QuoteResponse (AJ): hit/lift or pass | — |
| Order | NewOrderSingle (D): previously quoted, limit, market | ExecutionReport (8): pending new, new, fill, reject |

## 4. Shared gateway kit (`common`)

* Session manager with entitlement check against refdata client.
* Inbound throttles (per session message rate).
* Quote key mapping (external id ⇄ quote key) for venues that impose their own ids.
* Latency stamps on entry and exit for every message.
