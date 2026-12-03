# turing-efx

Electronic FX market-making and execution platform: spot and forward pricing into client price ladders, quote distribution over FIX, a bank-owned portal and hosted venues, deal vetting and acceptance, dealer intervention for requests that need a human, and deal capture.

> **Status: design phase.** This branch holds the design set and the repository skeleton. No implementation yet.

## Architecture stack

![turing-efx architecture stack](docs/design/diagrams/architecture-stack.svg)

```mermaid
flowchart TB
  CL(["Clients: FIX API · portal users · hosted venues"])
  subgraph DIST["Distribution"]
    FIXG["fix-client-gateway"]
    PORT["client-portal-gateway"]
    VEN["venue-api-gateway"]
  end
  subgraph CORE["market-making-core"]
    QE["quote-engine"]
    DE["deal-engine"]
  end
  subgraph IN["Pricing inputs & intervention"]
    SRC["spot-rate-composer"]
    FCE["forward-curve-engine"]
    DIS["dealer-intervention-service"]
  end
  subgraph PT["Post-trade & reference"]
    DCS["deal-capture-service"]
    RCS["reference-config-service"]
  end
  subgraph UI["Desk & ops UIs"]
    FCC["forward-curve-console"]
    DIC["dealer-intervention-console"]
    RCC["reference-config-console"]
  end
  subgraph COM["common"]
    CON["conduit (Chronicle Queue / Map → Aeron)"]
    DOM["domain · codec · chrono · refdata-client · gateway-kit · testkit"]
  end
  CL <--> DIST
  DIST <--> CORE
  IN --> CORE
  CORE --> DCS
  RCS -.-> CORE
  UI --- IN
  UI --- RCS
  CORE --- COM
```

## Components

| Directory | Responsibility |
|---|---|
| [`common/`](common/) | Messaging abstraction (`conduit`), domain model, codecs, clock, reference-config client, gateway kit, test kit |
| [`market-making-core/quote-engine`](market-making-core/quote-engine/) | Pricing and quoting: band and distribution graphs, request intake and routing, quote cache, dispatch |
| [`market-making-core/deal-engine`](market-making-core/deal-engine/) | Order intake, vetting lanes, hold window, accept / reject |
| [`spot-rate-composer`](spot-rate-composer/) | Platform entry point: composes the spot ladder from the core ladder feed, hedge skews and desk controls |
| [`forward-curve-engine`](forward-curve-engine/) | Forward points per pair and tenor |
| [`forward-curve-console`](forward-curve-console/) | Forward desk UI |
| [`dealer-intervention-service`](dealer-intervention-service/) | Tickets, desk roster, dealer prices and decisions |
| [`dealer-intervention-console`](dealer-intervention-console/) | Dealer UI: tickets, pricing, RFQ watch, deal blotter |
| [`deal-capture-service`](deal-capture-service/) | Deal journal, deal document, settlement hand-off, deal stream |
| [`reference-config-service`](reference-config-service/) | Clients, channels, bands, profiles, limits, thresholds, roster, switches |
| [`reference-config-console`](reference-config-console/) | Onboarding and configuration UI |
| [`fix-client-gateway`](fix-client-gateway/) | Direct FIX sessions |
| [`client-portal-gateway`](client-portal-gateway/) | Bank-owned single-dealer portal |
| [`venue-api-gateway`](venue-api-gateway/) | Hosted venues and multi-dealer platforms via their APIs |

## Boundaries

| Lives here | Lives in other repositories |
|---|---|
| Everything from the spot rate composer onwards: market-making core, forward pricing, dealer intervention, deal capture, reference config, the three gateways, their UIs | Aggregation, quant models, cross-rate construction (**quant repo**) · exposure, hedge model, auto-hedger (**hedging repo**, talks to this platform only through the spot rate composer and the deal stream) · settlement and back office |

## Design set

All documents are available as Markdown source, self-contained HTML and PDF. The combined set is [`docs/design/pdf/turing-efx-design.pdf`](docs/design/pdf/turing-efx-design.pdf).

| # | Document | HTML | PDF |
|---|---|---|---|
| 01 | Scope, context and repository boundaries | [html](docs/design/html/01-scope-and-context.html) | [pdf](docs/design/pdf/01-scope-and-context.pdf) |
| 02 | Architecture overview | [html](docs/design/html/02-architecture-overview.html) | [pdf](docs/design/pdf/02-architecture-overview.pdf) |
| 03 | Domain vocabulary and shared model | [html](docs/design/html/03-domain-vocabulary.html) | [pdf](docs/design/pdf/03-domain-vocabulary.pdf) |
| 04 | Conduit — messaging abstraction | [html](docs/design/html/04-conduit-messaging.html) | [pdf](docs/design/pdf/04-conduit-messaging.pdf) |
| 05 | Quote engine — pricing pipeline | [html](docs/design/html/05-quote-engine-pricing.html) | [pdf](docs/design/pdf/05-quote-engine-pricing.pdf) |
| 06 | Quote request intake and routing | [html](docs/design/html/06-request-intake-and-routing.html) | [pdf](docs/design/pdf/06-request-intake-and-routing.pdf) |
| 07 | Quote handling, ring cache and dispatch | [html](docs/design/html/07-quote-cache-and-dispatch.html) | [pdf](docs/design/pdf/07-quote-cache-and-dispatch.pdf) |
| 08 | Deal engine — vetting pipeline | [html](docs/design/html/08-deal-engine-vetting.html) | [pdf](docs/design/pdf/08-deal-engine-vetting.pdf) |
| 09 | Dealer intervention — service and console | [html](docs/design/html/09-dealer-intervention.html) | [pdf](docs/design/pdf/09-dealer-intervention.pdf) |
| 10 | Spot rate composer, forward curve engine and console | [html](docs/design/html/10-spot-and-forward-pricing.html) | [pdf](docs/design/pdf/10-spot-and-forward-pricing.pdf) |
| 11 | Deal capture service | [html](docs/design/html/11-deal-capture.html) | [pdf](docs/design/pdf/11-deal-capture.pdf) |
| 12 | Reference config service, client library and console | [html](docs/design/html/12-reference-config.html) | [pdf](docs/design/pdf/12-reference-config.pdf) |
| 13 | Client gateways | [html](docs/design/html/13-client-gateways.html) | [pdf](docs/design/pdf/13-client-gateways.pdf) |
| 14 | Non-functional design | [html](docs/design/html/14-non-functional-design.html) | [pdf](docs/design/pdf/14-non-functional-design.pdf) |
| 15 | Repository layout, roadmap and open questions | [html](docs/design/html/15-repository-layout-and-roadmap.html) | [pdf](docs/design/pdf/15-repository-layout-and-roadmap.pdf) |

## Building the design set

Edit the Markdown under `docs/design/src/`, then:

```bash
python3 docs/tools/build_docs.py
```

Requires `pandoc`, mermaid-cli (`mmdc`) and a Chromium-based browser (set `CHROME` / `MMDC` if they are not on the path).
