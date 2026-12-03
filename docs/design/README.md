# turing-efx design set

Markdown sources live in [`src/`](src/). The rendered dark HTML site is in [`site/`](site/index.html) and the combined light PDF is [`pdf/turing-efx-design.pdf`](pdf/turing-efx-design.pdf). Stacked diagrams are in [`diagrams/`](diagrams/), each in a dark and a light version.

| # | Document | What it covers |
|---|---|---|
| 01 | [Scope, context and repository boundaries](src/01-scope-and-context.md) | What this repository builds, what comes from the quant and hedging repositories, what goes to settlement. |
| 02 | [Architecture overview](src/02-architecture-overview.md) | The stacked architecture, the price and deal paths, the three main journeys, deployment and technology baseline. |
| 03 | [Domain vocabulary and shared model](src/03-domain-vocabulary.md) | Ladders, bands, channels, quotes, orders, deals; the shared model and key formats. |
| 04 | [Conduit — messaging abstraction](src/04-conduit-messaging.md) | Stream, keyed-state and request/reply interfaces; Chronicle first, Aeron later; channel catalogue. |
| 05 | [Quote engine — pricing pipeline](src/05-quote-engine-pricing.md) | Band graph and distribution graph node by node, batch fencing, safety gate, subscription wiring. |
| 06 | [Quote request intake and routing](src/06-request-intake-and-routing.md) | Intake checks, admission rules, auto versus dealer routing with fallback, the client RFQ flow. |
| 07 | [Quote handling, ring cache and dispatch](src/07-quote-cache-and-dispatch.md) | Quote keys, the quote ring cache, bulk quote dispatch and outbound guards. |
| 08 | [Deal engine — vetting pipeline](src/08-deal-engine-vetting.md) | Order intake, vetting lanes with account affinity, pre-hold rules, hold window, accept and reject. |
| 09 | [Dealer intervention — service and console](src/09-dealer-intervention.md) | Ticket lifecycle, desk roster, the four dealer flows and the dealer console. |
| 10 | [Spot rate composer, forward curve engine and console](src/10-spot-and-forward-pricing.md) | Platform entry point, hedge skew and desk controls, forward curve building and the forward desk UI. |
| 11 | [Deal capture service](src/11-deal-capture.md) | Deal journal, deal document, settlement hand-off and the deal stream. |
| 12 | [Reference config service, client library and console](src/12-reference-config.md) | What configuration holds, change rules, snapshot + delta client, onboarding console. |
| 13 | [Client gateways](src/13-client-gateways.md) | FIX, portal and venue gateways: shared design, flows and FIX mapping. |
| 14 | [Non-functional design](src/14-non-functional-design.md) | Threading, failover, deterministic replay, observability, security and testing. |
| 15 | [Repository layout, roadmap and open questions](src/15-repository-layout-and-roadmap.md) | Module layout, dependency rules, phased roadmap and the questions still open. |

## Building

```bash
python3 docs/tools/diagrams.py      # stacked diagrams (needs Graphviz and rsvg-convert)
python3 docs/tools/build_docs.py    # dark HTML site + light PDF (needs pandoc and Playwright)
```

`build_docs.py` renders Mermaid in a headless browser, so the HTML is self-contained. Point it at a local `mermaid.min.js` with `--mermaid-js` or `MERMAID_JS`, otherwise it fetches Mermaid 11 from jsDelivr at build time. Set `CHROME` to use an installed Chrome instead of Playwright's Chromium.
