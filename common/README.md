# common

Shared libraries used by every component.

## Contents

- `conduit/` — messaging abstraction (Chronicle Queue / Map first, Aeron later)
- `domain/` — shared model: ladders, instruments, requests, quotes, orders, deals
- `codec/` — flyweight binary codecs generated from schemas
- `chrono/` — clock abstraction for live running and replay
- `refdata-client/` — snapshot + delta client for reference config
- `gateway-kit/` — session manager, throttles and id mapping shared by the gateways
- `testkit/` — scripted clients and dealers, recorded ladders, replay harness

## Design

- [03-domain-vocabulary](../docs/design/site/03-domain-vocabulary.html) ([source](../docs/design/src/03-domain-vocabulary.md))
- [04-conduit-messaging](../docs/design/site/04-conduit-messaging.html) ([source](../docs/design/src/04-conduit-messaging.md))

_Status: design phase. No implementation yet._
