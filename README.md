# turing-efx

Electronic FX market making and execution for the Turing platform.

> **Status: thin slice.** One EUR/USD streaming path works end to end: mock upstream, quote engine, client price cache, deal vetting, trade booker, mock settlement and reconciliation, over FIX.

## What it does

A bank's FX desk streams prices to clients, answers their requests for quote, and takes their deals, all
within milliseconds and all against prices it is willing to stand behind. turing-efx is the part of the
platform that does this, from a composed spot price onwards:

1. **Takes in the market view.** The spot rate composer receives the core price ladder from the quant
   repository, applies the hedging team's skew and the spot desk's controls, and publishes one spot ladder
   per pair. The forward curve engine builds forward points per tenor from the broker curve and the forward desk.
2. **Shapes prices for each client.** The quote engine runs every spot ladder through a band graph (spread,
   skew, widening, emergency pull, rounding) and a distribution graph per channel (client sizes, forward
   points, a final safety gate), then stamps each quote with a key and keeps it in a ring cache.
3. **Publishes them.** Three gateways carry quotes out and requests and orders in: direct FIX sessions, the
   bank's own portal, and hosted venues and multi-dealer platforms.
4. **Takes deals.** The deal engine finds the quote an order refers to and vets it on single-threaded lanes:
   credit, limits, distance to mid, quote expiry, and a hold window for streaming. It then accepts or rejects.
5. **Lets dealers step in.** Requests that are too large, for a pair in manual mode, or that auto pricing
   cannot answer are offered to the dealers covering that pair, who claim, price and confirm them from their console.
6. **Captures every deal.** Deal capture journals the deal, builds the deal document for settlement and
   publishes the deal stream the hedging repository listens to.

## Architecture

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/design/diagrams/architecture-dark.svg">
  <img alt="turing-efx architecture stack" src="docs/design/diagrams/architecture-light.svg">
</picture>

Prices flow from top to bottom. Each tier talks to the next only through named conduit channels, so any
process can be restarted, replayed or moved to another host without the others noticing. Reference config
and dealer intervention sit beside the core; deals leave it downwards to deal capture and settlement.

### Price path: spot ladder to client quote

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/design/diagrams/price-path-dark.svg">
  <img alt="Price path" src="docs/design/diagrams/price-path-light.svg">
</picture>

### Deal path: client order to captured deal

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/design/diagrams/deal-path-dark.svg">
  <img alt="Deal path" src="docs/design/diagrams/deal-path-light.svg">
</picture>

### Dealer intervention

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/design/diagrams/dealer-intervention-dark.svg">
  <img alt="Dealer intervention" src="docs/design/diagrams/dealer-intervention-light.svg">
</picture>

### Repository boundaries

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/design/diagrams/repository-boundaries-dark.svg">
  <img alt="Repository boundaries" src="docs/design/diagrams/repository-boundaries-light.svg">
</picture>

| Lives here | Lives in other repositories |
|---|---|
| Everything from the spot rate composer onwards: market-making core, forward pricing, dealer intervention, deal capture, reference config, the three gateways and their UIs | Aggregation, quant models, cross-rate construction (**quant repo**) · exposure, hedge model, auto-hedger (**hedging repo**, which talks to this platform only through the spot rate composer and the deal stream) · settlement and back office |

**Design:** [HTML site](docs/design/site/index.html) · [PDF](docs/design/pdf/turing-efx-design.pdf) · [Markdown sources](docs/design/README.md)

## Components

| Directory | What it is |
|---|---|
| [`common/`](common/) | `conduit` messaging abstraction, domain model, codecs, clock, reference-config client, gateway kit, test kit |
| [`market-making-core/quote-engine`](market-making-core/quote-engine/) | Pricing and quoting: band and distribution graphs, request intake and routing, quote ring cache, dispatch |
| [`market-making-core/deal-engine`](market-making-core/deal-engine/) | Order intake, vetting lanes, hold window, accept / reject |
| [`spot-rate-composer`](spot-rate-composer/) | Platform entry point: spot ladder from the core ladder feed, hedge skews and desk controls |
| [`forward-curve-engine`](forward-curve-engine/) | Forward points per pair and tenor |
| [`forward-curve-console`](forward-curve-console/) | Forward desk UI |
| [`dealer-intervention-service`](dealer-intervention-service/) | Tickets, desk roster, dealer prices and decisions |
| [`dealer-intervention-console`](dealer-intervention-console/) | Dealer UI: tickets, pricing, RFQ watch, deal blotter |
| [`deal-capture-service`](deal-capture-service/) | Deal journal, deal document, settlement hand-off, deal stream |
| [`reference-config-service`](reference-config-service/) | Clients, channels, bands, profiles, limits, thresholds, roster, switches |
| [`reference-config-console`](reference-config-console/) | Onboarding and configuration UI |
| [`fix-client-gateway`](fix-client-gateway/) | Direct FIX sessions |
| [`client-portal-gateway`](client-portal-gateway/) | Bank-owned single-dealer portal |
| [`venue-api-gateway`](venue-api-gateway/) | Hosted venues and multi-dealer platforms through their APIs |
| [`simulators/`](simulators/) | Mock upstream, mock settlement + reconciler, FIX test client |
| [`devstack/`](devstack/) | Wiring of the whole stack, node launcher, end to end tests |
| [`config/`](config/) | Reference config used until reference-config-service exists |

## Design set

| # | Document | What it covers |
|---|---|---|
| 01 | [Scope, context and repository boundaries](docs/design/site/01-scope-and-context.html) | What this repository builds and what crosses its boundary |
| 02 | [Architecture overview](docs/design/site/02-architecture-overview.html) | Stacked architecture, price and deal paths, journeys, deployment |
| 03 | [Domain vocabulary and shared model](docs/design/site/03-domain-vocabulary.html) | The terms every component uses; shared model; key formats |
| 04 | [Conduit — messaging abstraction](docs/design/site/04-conduit-messaging.html) | Stream / keyed state / request-reply; Chronicle first, Aeron later |
| 05 | [Quote engine — pricing pipeline](docs/design/site/05-quote-engine-pricing.html) | Band graph and distribution graph node by node |
| 06 | [Quote request intake and routing](docs/design/site/06-request-intake-and-routing.html) | Admission rules, auto versus dealer routing, client RFQ flow |
| 07 | [Quote handling, ring cache and dispatch](docs/design/site/07-quote-cache-and-dispatch.html) | Quote keys, ring cache, bulk quotes, outbound guards |
| 08 | [Deal engine — vetting pipeline](docs/design/site/08-deal-engine-vetting.html) | Vetting lanes, pre-hold rules, hold window, accept / reject |
| 09 | [Dealer intervention — service and console](docs/design/site/09-dealer-intervention.html) | Ticket lifecycle and the four dealer flows |
| 10 | [Spot rate composer, forward curve engine and console](docs/design/site/10-spot-and-forward-pricing.html) | Platform entry point and forward pricing |
| 11 | [Deal capture service](docs/design/site/11-deal-capture.html) | Journal, deal document, settlement hand-off |
| 12 | [Reference config service, client library and console](docs/design/site/12-reference-config.html) | Configuration, change rules, onboarding |
| 13 | [Client gateways](docs/design/site/13-client-gateways.html) | FIX, portal and venue gateways |
| 14 | [Non-functional design](docs/design/site/14-non-functional-design.html) | Threading, failover, replay, observability, security, testing |
| 15 | [Repository layout, roadmap and open questions](docs/design/site/15-repository-layout-and-roadmap.html) | Modules, dependency rules, phases, open questions |

## Running the thin slice

Requires JDK 21. The Gradle wrapper fetches everything else.

```bash
./gradlew build                                   # compile and run all tests
./gradlew :devstack:launcher:run                  # node on Chronicle Queue, FIX acceptor on 9878
./gradlew :simulators:fix-test-client:run         # in another terminal: subscribe EUR/USD 1m, buy, sell
```

The node prints quotes sent, deals accepted / rejected by reason, deals captured and the reconciliation
every 10 seconds. Queues are written under `data/`, delete it for a clean start.
`--args="--transport inmem"` runs the node without Chronicle.

| Piece | Where |
|---|---|
| Mock upstream, random walk EURUSD ladder (1m to 25m) | `simulators/upstream-sim` |
| Pricing loop: band graph, distribution graph, safety gate, quote keys | `market-making-core/quote-engine` |
| Client price cache (ring of 1024 per channel and pair) | `market-making-core/quote-engine` `cache/` |
| Vetting lanes and circuit breakers, hold window, last look check | `market-making-core/deal-engine` |
| Trade booker, deal XML onto the durable hand-off queue | `deal-capture-service` |
| Mock settlement and the reconciler (client fill vs booking vs settlement) | `simulators/settlement-sim` |
| FIX 4.4 gateway (35=V/W/Y, 35=D/8) and the FIX test client | `fix-client-gateway`, `simulators/fix-test-client` |
| Wiring and end to end tests | `devstack/wiring`, `devstack/launcher` |

Reference config for the slice is `config/turing-efx.yaml` (client ACME on session ACME-FIX).

## Building the design set

Edit the Markdown under `docs/design/src/` or the diagram specs in `docs/tools/diagrams.py`, then:

```bash
python3 docs/tools/diagrams.py      # stacked diagrams, dark + light (Graphviz, rsvg-convert)
python3 docs/tools/build_docs.py    # dark HTML site + light PDF (pandoc, Playwright)
```
