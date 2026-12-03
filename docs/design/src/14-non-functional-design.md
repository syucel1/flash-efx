# 14 · Non-functional Design

> threading · resilience · replay · observability · security

## 1. Threading model

| Component | Threads | Rule |
|---|---|---|
| spot-rate-composer | 1 pricing loop per pair group | Single writer of the spot ladder per pair. |
| quote-engine | 1 pricing loop per pair group; 1 dispatch loop | Band and distribution graphs, ring cache and request ledger written only by the pricing loop. |
| deal-engine | 1 intake loop; N vetting lanes (default 4) | A deal is processed on one lane end to end; account affinity keeps order per client. |
| Gateways | 1 I/O loop per session group | No business logic. |
| Services | Event loops per partition | Single writer per partition key. |

All hot-path loops are pinned to isolated cores and busy-spin; idle strategies are configurable per environment.

## 2. Resilience

```mermaid
flowchart LR
  P["primary"] -->|writes journal| J[("conduit journal")]
  J -->|tails| S["warm standby"]
  HB["heartbeat + lease"] --- P
  HB --- S
  S -->|lease lost by primary| PR["promote:<br/>finish replay, take writer role"]
  classDef core fill:#fde9f2,stroke:#db2777,color:#831843
  classDef msg fill:#eef0ff,stroke:#4f46e5,color:#312e81
  class P,S,HB,PR core
  class J msg
```

* **Primary + warm standby** per core component, both reading the same input journals.
* The standby replays the journal and keeps the same in-memory state, but does not publish.
* A lease decides the writer. On failover, the standby finishes replay to the journal end, takes the lease, and starts publishing with sequence continuity.
* Gateways reconnect sessions; FIX sequence state is persisted.
* On any doubt about price state after failover, the core starts with all ladders **indicative** until fresh spot ladders arrive.

## 3. Determinism and replay

* Every input to the core (spot ladders, forward points, desk controls, config deltas, requests, orders, dealer events, clock ticks) is journalled.
* Business code reads time only from `common/chrono`, never from the system clock, so a replay reproduces every decision.
* A **replay harness** runs a day's journal through a component with the in-memory conduit binding and compares outputs.

## 4. Observability

| Signal | Detail |
|---|---|
| Latency | Nanosecond stamps at each hop; histograms per hop and per pair, exported every second. |
| Audit | Every request, quote (sampled), order, vetting decision with reason, deal and config change on `ops.audit`. |
| Health | Per component: role, lag behind journal, loop duty cycle, back-pressure counts. |
| Alerts | Safety gate failures, stale inputs, guard trips, lane backlog, failover. |

## 5. Security and entitlements

* UIs authenticate through the bank's single sign-on; roles: viewer, dealer, desk head, config editor, config approver, operations.
* Every UI action carries the user identity into the audit stream.
* Gateways authenticate sessions and map them to accounts; entitlement is checked at intake and again in vetting.
* Configuration changes above a risk level need a second approver.

## 6. Testing strategy

| Level | Approach |
|---|---|
| Unit | Each pricing node and vetting rule tested in isolation with table-driven cases. |
| Graph | Band and distribution graphs run against recorded ladders; outputs compared with golden files. |
| Component | In-memory conduit binding; scripted clients and dealers. |
| Replay | Production-like journals replayed; outputs diffed. |
| Performance | Latency benchmarks per hop in CI on a pinned runner; allocation checks. |
| Transport | Same component tests run on the Chronicle binding and, later, the Aeron binding. |
