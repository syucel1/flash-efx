# 04 · Conduit — Messaging Abstraction

> turing-efx design phase

## 1. Goal

Components never import a transport library. They use **conduit**, a small set of interfaces in `common/conduit`. Phase 1 binds conduit to **Chronicle Queue** and **Chronicle Map**; phase 2 adds **Aeron**. Moving a flow from one transport to another is a configuration change.

## 2. Three communication shapes

Every interaction in the platform is one of three shapes. Conduit exposes one interface per shape.

| Shape | Interface | Semantics | Phase 1 binding | Phase 2 binding |
|---|---|---|---|---|
| **Stream** | `StreamPublisher<T>`, `StreamSubscriber<T>` | Ordered, journalled, replayable events. | Chronicle Queue | Aeron (+ Aeron Archive for replay) |
| **Keyed state** | `StateWriter<K,V>`, `StateReader<K,V>` | Latest value per key; readers poll or get change notifications. | Chronicle Map | Aeron stream of deltas into a local map |
| **Request / reply** | `Requester<Q,R>`, `Responder<Q,R>` | Correlated pair of streams with timeout. | Two Chronicle Queues | Two Aeron streams |

```mermaid
classDiagram
  class Conduit {
    +stream(spec) StreamChannel
    +state(spec) StateChannel
    +requestReply(spec) RpcChannel
  }
  class StreamPublisher {
    +offer(encoder) long
  }
  class StreamSubscriber {
    +poll(handler, limit) int
    +seekTo(position)
  }
  class StateWriter {
    +put(key, encoder)
    +remove(key)
  }
  class StateReader {
    +get(key, decoder) boolean
    +onChange(listener)
  }
  class TransportBinding {
    <<interface>>
    +openStream()
    +openState()
    +openRpc()
  }
  class ChronicleQueueBinding
  class ChronicleMapBinding
  class AeronBinding
  Conduit --> TransportBinding
  Conduit ..> StreamPublisher
  Conduit ..> StreamSubscriber
  Conduit ..> StateWriter
  Conduit ..> StateReader
  TransportBinding <|.. ChronicleQueueBinding
  TransportBinding <|.. ChronicleMapBinding
  TransportBinding <|.. AeronBinding
```

## 3. Rules the API enforces

1. **No allocation on the hot path.** Publishers take an encoder callback that writes into the transport's buffer; subscribers get a flyweight decoder over the buffer.
2. **Poll, don't push.** Subscribers are polled from the owning event loop (duty cycle), so threading stays in the component's hands.
3. **Back-pressure is explicit.** `offer` returns a position or a negative code (`BACK_PRESSURED`, `NOT_CONNECTED`, `CLOSED`); callers decide to retry, drop or conflate.
4. **Every message has a header**: schema id, version, source node, sequence, source timestamp (nanos), correlation id.
5. **Positions are durable.** Subscribers checkpoint their position so a restart resumes exactly where it stopped (streams) or rebuilds from the map (state).

## 4. Channel catalogue

Channels are declared in configuration (`conduit-channels.yaml`), not in code. The table is the phase-1 plan.

| Channel | Shape | Writer → readers | Binding |
|---|---|---|---|
| `price.core-ladder.<pair>` | stream | quant repo → spot-rate-composer | Queue |
| `price.skew` | state (pair → skew) | hedging repo → spot-rate-composer | Map |
| `price.spot-ladder` | stream | spot-rate-composer → quote-engine | Queue |
| `price.spot-ladder.latest` | state (pair → ladder) | spot-rate-composer → UIs, deal-engine | Map |
| `price.forward-points` | state (pair+tenor → points) | forward-curve-engine → quote-engine, deal-engine | Map |
| `desk.spot-controls` | state | console / control API → spot-rate-composer | Map |
| `desk.forward-controls` | state | forward-curve-console → forward-curve-engine | Map |
| `gw.inbound.<gateway>` | stream | gateway → market-making-core | Queue |
| `gw.outbound.<gateway>` | stream | market-making-core → gateway | Queue |
| `intervention.ticket` | stream | quote-engine → dealer-intervention-service | Queue |
| `intervention.dealer-event` | stream | dealer-intervention-service → quote-engine / deal-engine | Queue |
| `deal.accepted` | stream | deal-engine → deal-capture-service | Queue |
| `deal.stream` | stream | deal-capture-service → hedging repo, UIs | Queue |
| `deal.settlement-handoff` | stream (durable, retained) | deal-capture-service → settlement | Queue |
| `refdata.snapshot` / `refdata.delta` | state + stream | reference-config-service → all | Map + Queue |
| `ops.audit` | stream | all → audit store | Queue |
| `ops.health` | state | all → monitoring | Map |

## 5. Why these transports

| Need | Phase 1 (Chronicle) | Phase 2 (Aeron) |
|---|---|---|
| Sub-microsecond IPC on one host | Memory-mapped queue files | IPC publications |
| Cross-host | Queue replication | UDP unicast / multicast |
| Replay of a day | Queue files are the journal | Archive |
| Latest-value sharing | Map | Local map fed by a delta stream |

Phase 2 is not a rewrite: the binding is swapped per channel. A channel can even be bound to both (dual-write) during migration, with a comparator checking they agree.

## 6. Module layout

```
common/conduit/
  conduit-api/            interfaces, ChannelSpec, error codes, header layout
  conduit-chronicle/      Queue and Map bindings
  conduit-aeron/          (phase 2) stream, state and rpc bindings
  conduit-inmem/          deterministic in-memory binding for tests and replay
  conduit-config/         channel catalogue loader and validation
```
