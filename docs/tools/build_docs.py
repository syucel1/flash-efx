#!/usr/bin/env python3
"""
Build the turing-efx design set: Markdown -> dark static HTML site + light combined PDF.

  docs/design/src/*.md        sources (one document each, numbered 01..15)
  docs/design/diagrams/*.svg  stacked diagrams from docs/tools/diagrams.py (dark + light)
  docs/design/site/*.html     dark site: sidebar, search, on-page contents, pager, landing cards
  docs/design/pdf/turing-efx-design.pdf   light combined PDF with cover and contents

Mermaid diagrams are rendered in a headless browser and inlined as SVG, so every HTML
page is self-contained (no CDN at view time). Mermaid flowcharts tag their nodes with a
component class (client, gateway, core, pricing, human, post, ref, msg, ext, warn). The
classDef lines in the Markdown use the light palette (so GitHub shows colours); at build
time they are swapped for the palette of the target theme. Stacked diagrams referenced as
`../diagrams/<name>-light.svg` are inlined in their dark version on the site and their
light version in the PDF.

Requirements:
  - pandoc >= 2.9 on PATH
  - Python 3.10+, `pip install playwright` and either `playwright install chromium`
    or CHROME=/path/to/chrome
  - mermaid.min.js (v11): --mermaid-js PATH, or MERMAID_JS, or fetched from jsDelivr

Usage:
  python3 docs/tools/build_docs.py            # site + PDF
  python3 docs/tools/build_docs.py --no-pdf   # site only
"""
from __future__ import annotations

import argparse
import datetime as dt
import html
import json
import os
import re
import shutil
import subprocess
import sys
from dataclasses import dataclass, field
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DESIGN = ROOT / "docs" / "design"
SRC = DESIGN / "src"
SITE = DESIGN / "site"
PDF_DIR = DESIGN / "pdf"
DIAGRAMS = DESIGN / "diagrams"
TOOLS = Path(__file__).resolve().parent
SITE_CSS = TOOLS / "site.css"
PRINT_CSS = TOOLS / "print.css"
MERMAID_CDN = "https://cdn.jsdelivr.net/npm/mermaid@11/dist/mermaid.min.js"
PDF_NAME = "turing-efx-design.pdf"
PROJECT = "turing-efx"

# Component palette for Mermaid nodes: (fill, stroke, text) per theme.
PALETTE = {
    "dark": {
        "client":  ("#1c2330", "#94a3b8", "#e2e8f0"),
        "gateway": ("#3a2a10", "#f5a524", "#ffe4b5"),
        "core":    ("#46192d", "#f472b6", "#fce7f3"),
        "pricing": ("#122c4d", "#60a5fa", "#dbeafe"),
        "human":   ("#0e3a35", "#2dd4bf", "#ccfbf1"),
        "post":    ("#12361f", "#4ade80", "#dcfce7"),
        "ref":     ("#2b1d4f", "#a78bfa", "#ede9fe"),
        "msg":     ("#1e2250", "#818cf8", "#e0e7ff"),
        "ext":     ("#151b24", "#64748b", "#cbd5e1"),
        "warn":    ("#451a1a", "#f87171", "#fee2e2"),
    },
    "light": {
        "client":  ("#f1f5f9", "#64748b", "#1e293b"),
        "gateway": ("#fff4e0", "#d97706", "#78350f"),
        "core":    ("#fde9f2", "#db2777", "#831843"),
        "pricing": ("#e8f1fe", "#2563eb", "#1e3a8a"),
        "human":   ("#e6fbf7", "#0d9488", "#134e4a"),
        "post":    ("#e9fbef", "#16a34a", "#14532d"),
        "ref":     ("#f1ecfe", "#7c3aed", "#4c1d95"),
        "msg":     ("#eef0ff", "#4f46e5", "#312e81"),
        "ext":     ("#f8fafc", "#94a3b8", "#334155"),
        "warn":    ("#fef2f2", "#dc2626", "#7f1d1d"),
    },
}

MERMAID_THEME = {
    "dark": {
        "darkMode": True, "background": "#0d1117", "fontFamily": "Inter, Segoe UI, Helvetica, Arial, sans-serif",
        "primaryColor": "#18202c", "primaryTextColor": "#e6edf3", "primaryBorderColor": "#3b4a5e",
        "secondaryColor": "#18202c", "tertiaryColor": "#121924", "lineColor": "#7d8ba0", "textColor": "#c9d4e0",
        "clusterBkg": "#111823", "clusterBorder": "#2a3646", "titleColor": "#9fb0c4", "edgeLabelBackground": "#0d1117",
        "actorBkg": "#46192d", "actorBorder": "#f472b6", "actorTextColor": "#fce7f3", "actorLineColor": "#3b4a5e",
        "signalColor": "#c9d4e0", "signalTextColor": "#c9d4e0", "labelBoxBkgColor": "#18202c",
        "labelBoxBorderColor": "#3b4a5e", "labelTextColor": "#e6edf3", "loopTextColor": "#c9d4e0",
        "noteBkgColor": "#3a2a10", "noteBorderColor": "#f5a524", "noteTextColor": "#ffe4b5",
        "activationBkgColor": "#122c4d", "activationBorderColor": "#60a5fa", "sequenceNumberColor": "#0d1117",
        "stateBkg": "#0e3a35", "stateBorder": "#2dd4bf", "transitionColor": "#7d8ba0", "transitionLabelColor": "#c9d4e0",
        "classText": "#e6edf3",
    },
    "light": {
        "darkMode": False, "background": "#ffffff", "fontFamily": "Inter, Segoe UI, Helvetica, Arial, sans-serif",
        "primaryColor": "#f4f6f9", "primaryTextColor": "#1d2230", "primaryBorderColor": "#c5ccd6",
        "secondaryColor": "#f4f6f9", "tertiaryColor": "#f8fafc", "lineColor": "#6b7686", "textColor": "#334155",
        "clusterBkg": "#f8fafc", "clusterBorder": "#d5dbe3", "titleColor": "#475569", "edgeLabelBackground": "#ffffff",
        "actorBkg": "#fde9f2", "actorBorder": "#db2777", "actorTextColor": "#831843", "actorLineColor": "#94a3b8",
        "signalColor": "#334155", "signalTextColor": "#334155", "labelBoxBkgColor": "#f4f6f9",
        "labelBoxBorderColor": "#c5ccd6", "labelTextColor": "#1d2230", "loopTextColor": "#334155",
        "noteBkgColor": "#fff4e0", "noteBorderColor": "#d97706", "noteTextColor": "#78350f",
        "activationBkgColor": "#e8f1fe", "activationBorderColor": "#2563eb", "sequenceNumberColor": "#ffffff",
    },
}

# Accent per document (matches the component palette).
DOC_ACCENT = {"01": "client", "02": "core", "03": "msg", "04": "msg", "05": "core", "06": "core", "07": "core",
              "08": "core", "09": "human", "10": "pricing", "11": "post", "12": "ref", "13": "gateway",
              "14": "warn", "15": "client"}
GROUPS = [("Foundations", ["01", "02", "03", "04"]),
          ("Market-making core", ["05", "06", "07", "08"]),
          ("Around the core", ["09", "10", "11", "12", "13"]),
          ("Running it", ["14", "15"])]


@dataclass
class Doc:
    src: Path
    out: str
    num: str
    title: str = ""
    subtitle: str = ""
    summary: str = ""
    body: str = ""
    toc: list[tuple[int, str, str]] = field(default_factory=list)


# ---------------------------------------------------------------- markdown -> html

def pandoc_fragment(md_text: str) -> str:
    res = subprocess.run(["pandoc", "-f", "gfm+attributes", "-t", "html5", "--highlight-style=pygments"],
                         input=md_text.encode("utf-8"), capture_output=True, check=True)
    return rewrite_links(res.stdout.decode("utf-8"))


def rewrite_links(body: str) -> str:
    return re.sub(r'href="(?:src/)?(\d\d-[^"#:]+?)\.md(#[^"]*)?"', lambda m: f'href="{m.group(1)}.html{m.group(2) or ""}"', body)


def strip_tags(s: str) -> str:
    return html.unescape(re.sub(r"<[^>]+>", "", s)).strip()


def extract_toc(body: str) -> list[tuple[int, str, str]]:
    return [(int(m.group(1)), m.group(2), strip_tags(m.group(3)))
            for m in re.finditer(r'<h([23]) id="([^"]+)"[^>]*>(.*?)</h\1>', body, re.S)]


def svg_inline(name: str, theme: str) -> str:
    svg = (DIAGRAMS / f"{name}-{theme}.svg").read_text(encoding="utf-8")
    svg = re.sub(r"<\?xml.*?\?>", "", svg, flags=re.S)
    svg = re.sub(r"<!DOCTYPE.*?>", "", svg, flags=re.S)
    svg = re.sub(r"<!--.*?-->", "", svg, flags=re.S)
    return svg.strip()


def inline_stacked(body: str, theme: str) -> str:
    """Replace <img src="../diagrams/<name>-light.svg"> with the inline SVG of the theme."""
    def repl(m: re.Match) -> str:
        name, alt = m.group(1), html.unescape(m.group(2) or "")
        cap = f"<figcaption>{html.escape(alt)}</figcaption>" if alt else ""
        return f'<figure class="diagram stack">{svg_inline(name, theme)}{cap}</figure>'
    pat = r'(?:<figure>\s*)?(?:<p>)?<img src="\.\./diagrams/([a-z0-9-]+)-light\.svg"(?:\s+alt="([^"]*)")?\s*/?>(?:</p>)?(?:\s*<figcaption.*?</figcaption>\s*</figure>)?'
    return re.sub(pat, repl, body, flags=re.S)


def readme_summaries() -> dict[str, str]:
    text = (DESIGN / "README.md").read_text(encoding="utf-8")
    return {m.group(1): m.group(2).strip()
            for m in re.finditer(r"^\|\s*(\d\d)\s*\|\s*\[[^\]]+\]\([^)]+\)\s*\|\s*([^|]+?)\s*\|", text, re.M)}


def load_docs() -> list[Doc]:
    summaries = readme_summaries()
    docs = []
    for src in sorted(SRC.glob("[0-9][0-9]-*.md")):
        md = src.read_text(encoding="utf-8")
        d = Doc(src, src.stem + ".html", src.stem[:2])
        d.title = next((l[2:].strip() for l in md.splitlines() if l.startswith("# ")), src.stem)
        sub = re.search(r"^> (.+)$", md, re.M)
        d.subtitle = sub.group(1).strip() if sub else ""
        d.summary = summaries.get(d.num, "")
        d.body = pandoc_fragment(md)
        d.toc = extract_toc(d.body)
        docs.append(d)
    return docs


# ---------------------------------------------------------------- page chrome

def short_title(d: Doc) -> str:
    return re.sub(r"^\d\d\s*·\s*", "", d.title)


def accent(d: Doc) -> str:
    return DOC_ACCENT.get(d.num, "core")


def sidebar(docs: list[Doc], current: str) -> str:
    by_num = {d.num: d for d in docs}
    parts = ['<nav class="sidebar" aria-label="Documentation">',
             '<div class="search"><input id="q" type="search" placeholder="Search headings..." autocomplete="off">'
             '<ul id="results" class="results"></ul></div>',
             f'<a class="nav-home{" current" if current == "index.html" else ""}" href="index.html">Home</a>']
    for group, nums in GROUPS:
        items = [by_num[n] for n in nums if n in by_num]
        parts.append(f'<div class="nav-group">{group}</div><ul>')
        for d in items:
            cls = " current" if d.out == current else ""
            parts.append(f'<li><a class="nav-link{cls} acc-{accent(d)}" href="{d.out}">'
                         f'<span class="num">{d.num}</span><span>{html.escape(short_title(d))}</span></a></li>')
        parts.append("</ul>")
    parts.append(f'<div class="nav-group">Downloads</div><ul><li><a class="nav-link" href="../pdf/{PDF_NAME}">'
                 '<span class="num">PDF</span><span>Full design set</span></a></li></ul></nav>')
    return "".join(parts)


def toc_html(toc: list[tuple[int, str, str]]) -> str:
    if not toc:
        return ""
    lis = "".join(f'<li class="l{lvl}"><a href="#{hid}">{html.escape(txt)}</a></li>' for lvl, hid, txt in toc)
    return f'<aside class="toc"><div class="toc-title">On this page</div><ul>{lis}</ul></aside>'


def pager(prev: Doc | None, next_doc: Doc | None) -> str:
    def card(d: Doc | None, label: str, cls: str) -> str:
        if d is None:
            return "<span></span>"
        return (f'<a class="pager-card {cls}" href="{d.out}"><span class="pager-label">{label}</span>'
                f'<span class="pager-title">{html.escape(d.title)}</span></a>')
    return f'<div class="pager">{card(prev, "Previous", "prev")}{card(next_doc, "Next", "next")}</div>'


def topbar() -> str:
    return ('<header class="topbar"><button class="menu" aria-label="Toggle navigation" '
            'onclick="document.body.classList.toggle(\'nav-open\')">&#9776;</button>'
            f'<a class="logo" href="index.html"><span class="logo-mark"></span>{PROJECT}</a>'
            '<span class="pill">Design phase &middot; Draft v0.1</span><span class="spacer"></span>'
            f'<a class="top-link" href="../pdf/{PDF_NAME}">Download PDF</a></header>')


def mermaid_script(theme: str) -> str:
    defs = "\n".join(f"  classDef {k} fill:{f},stroke:{s},color:{c},stroke-width:1.5px"
                     for k, (f, s, c) in PALETTE[theme].items())
    defs += ("\n  classDef layer fill:#111823,stroke:#2a3646,color:#9fb0c4" if theme == "dark"
             else "\n  classDef layer fill:#f8fafc,stroke:#d5dbe3,color:#475569")
    cfg = {"startOnLoad": False, "theme": "base", "securityLevel": "strict",
           "themeVariables": MERMAID_THEME[theme],
           "flowchart": {"htmlLabels": True, "curve": "basis", "padding": 12, "nodeSpacing": 34, "rankSpacing": 44},
           "sequence": {"mirrorActors": False, "messageFontSize": 13, "actorFontSize": 14}}
    return f"""<script id="mermaid-loader" src="{MERMAID_CDN}"></script>
<script id="mermaid-init">
(function() {{
  var DEFS = {json.dumps(defs)};
  document.querySelectorAll('pre.mermaid').forEach(function(pre) {{
    var src = pre.textContent;
    if (/^\\s*(flowchart|graph)\\b/.test(src)) {{
      src = src.split('\\n').filter(function(l) {{ return !/^\\s*classDef\\s/.test(l); }}).join('\\n') + '\\n' + DEFS;
      var subs = (src.match(/^\\s*subgraph\\s+([A-Za-z0-9_]+)/gm) || []).map(function(s) {{ return s.trim().split(/\\s+/)[1]; }});
      if (subs.length) src += '\\n  class ' + subs.join(',') + ' layer';
    }}
    var fig = document.createElement('figure'); fig.className = 'diagram';
    var d = document.createElement('div'); d.className = 'mermaid'; d.textContent = src;
    fig.appendChild(d); pre.replaceWith(fig);
  }});
  mermaid.initialize({json.dumps(cfg)});
  mermaid.run({{ querySelector: 'div.mermaid' }})
    .then(function() {{ window.__mermaidDone = true; }})
    .catch(function(e) {{ console.error(e); window.__mermaidDone = true; }});
}})();
</script>"""


SITE_JS = """<script>
(function() {
  var bar = document.querySelector('.progress');
  function onScroll() {
    var h = document.documentElement, max = h.scrollHeight - h.clientHeight;
    if (bar) bar.style.width = (max > 0 ? (h.scrollTop / max) * 100 : 0) + '%';
  }
  document.addEventListener('scroll', onScroll, { passive: true }); onScroll();
  var links = Array.prototype.slice.call(document.querySelectorAll('.toc a'));
  if (links.length && 'IntersectionObserver' in window) {
    var map = {}; links.forEach(function(a) { map[a.getAttribute('href').slice(1)] = a; });
    var obs = new IntersectionObserver(function(entries) {
      entries.forEach(function(e) {
        if (e.isIntersecting) { links.forEach(function(a) { a.classList.remove('active'); });
          var a = map[e.target.id]; if (a) a.classList.add('active'); }
      });
    }, { rootMargin: '0px 0px -75% 0px' });
    Object.keys(map).forEach(function(id) { var el = document.getElementById(id); if (el) obs.observe(el); });
  }
  document.querySelectorAll('figure.diagram.stack').forEach(function(f) {
    f.addEventListener('click', function() { f.classList.toggle('zoom'); document.body.classList.toggle('zooming', f.classList.contains('zoom')); });
  });
  document.addEventListener('keydown', function(e) {
    if (e.key === 'Escape') document.querySelectorAll('figure.zoom').forEach(function(f) { f.classList.remove('zoom'); document.body.classList.remove('zooming'); });
  });
  var q = document.getElementById('q'), res = document.getElementById('results');
  var IDX = window.__SEARCH_INDEX || [];
  if (q) q.addEventListener('input', function() {
    var v = q.value.trim().toLowerCase(); res.innerHTML = '';
    if (v.length < 2) return;
    IDX.filter(function(e) { return e.t.toLowerCase().indexOf(v) >= 0; }).slice(0, 12).forEach(function(e) {
      var li = document.createElement('li'), a = document.createElement('a');
      a.href = e.u; a.innerHTML = '<span class="r-doc"></span><span class="r-t"></span>';
      a.firstChild.textContent = e.d; a.lastChild.textContent = e.t; li.appendChild(a); res.appendChild(li);
    });
  });
})();
</script>"""


def site_page(title: str, body: str, nav: str, toc: str, css: str, body_cls: str, search_idx: str) -> str:
    built = dt.datetime.now().strftime("%Y-%m-%d %H:%M")
    return f"""<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{html.escape(title)} &middot; {PROJECT}</title>
<style>{css}</style></head>
<body class="{body_cls}"><div class="progress"></div>{topbar()}
<div class="layout">{nav}<main class="content">{body}
<footer>Generated from the Markdown sources in <code>docs/design/src</code> &middot; {built}</footer></main>{toc}</div>
<script>window.__SEARCH_INDEX = {search_idx};</script>
{SITE_JS}
{mermaid_script("dark")}
</body></html>"""


def landing_body(docs: list[Doc]) -> str:
    by_num = {d.num: d for d in docs}

    def cards(nums: list[str]) -> str:
        return "".join(
            f'<a class="card acc-{accent(d)}" href="{d.out}"><span class="card-num">{d.num}</span>'
            f'<span class="card-title">{html.escape(short_title(d))}</span>'
            f'<span class="card-desc">{html.escape(d.summary)}</span></a>'
            for d in (by_num[n] for n in nums if n in by_num))
    legend = "".join(f'<span class="chip acc-{k}">{lbl}</span>' for k, lbl in [
        ("pricing", "Pricing inputs"), ("core", "Market-making core"), ("gateway", "Distribution"),
        ("human", "Dealer intervention"), ("post", "Post-trade"), ("ref", "Reference config"),
        ("msg", "Messaging &amp; common"), ("client", "Clients &amp; other repos")])
    groups = "".join(f'<h2 id="{re.sub("[^a-z]+", "-", g.lower()).strip("-")}">{g}</h2><div class="cards">{cards(n)}</div>'
                     for g, n in GROUPS)
    return f"""<section class="hero">
<div class="eyebrow">turing electronic FX platform &middot; core e-trading</div>
<h1>Market making &amp; execution</h1>
<p class="lead">Takes a composed spot ladder and a forward curve, shapes them into client price ladders,
streams them over FIX, the bank's own portal and hosted venues, accepts client deals against those prices,
lets dealers step in when a request needs a human, and captures every deal for settlement.</p>
<div class="hero-stats"><div><b>Spot · outrights · swaps</b><span>products</span></div>
<div><b>Streaming + RFQ</b><span>flows</span></div>
<div><b>Auto + dealer intervention</b><span>pricing routes</span></div>
<div><b>Java 21 · Chronicle → Aeron</b><span>stack</span></div></div>
<div class="legend">{legend}</div></section>
<h2 id="architecture">Architecture</h2>
<figure class="diagram stack">{svg_inline("architecture", "dark")}</figure>
{groups}"""


def print_page(docs: list[Doc], css: str) -> str:
    toc = "".join(f"<li><span>{d.num}</span>{html.escape(short_title(d))}</li>" for d in docs)
    chapters = "".join(f'<section class="chapter">{inline_stacked(d.body, "light")}</section>' for d in docs)
    return f"""<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><title>{PROJECT} - Design</title><style>{css}</style></head>
<body class="print-doc">
<section class="cover"><div class="cover-band"></div><div class="eyebrow">turing electronic FX platform</div>
<h1>{PROJECT}</h1><p class="subtitle">Market making &amp; execution &mdash; design set</p>
<p class="meta">Design phase &middot; Draft v0.1 &middot; build {dt.date.today().isoformat()}</p></section>
<section class="toc-page"><h2>Contents</h2><ol class="contents">{toc}</ol></section>
{chapters}
{mermaid_script("light")}
</body></html>"""


# ---------------------------------------------------------------- render

def render(pages: dict[Path, str], pdf_source: Path | None, mermaid_js: str | None) -> None:
    from playwright.sync_api import sync_playwright
    chrome = os.environ.get("CHROME") or (shutil.which("google-chrome") if not os.environ.get("USE_PW_CHROMIUM") else None)
    with sync_playwright() as p:
        browser = p.chromium.launch(executable_path=chrome) if chrome else p.chromium.launch()
        ctx = browser.new_context(viewport={"width": 1440, "height": 900})
        if mermaid_js:
            js = Path(mermaid_js).read_bytes()
            ctx.route(MERMAID_CDN, lambda r: r.fulfill(body=js, content_type="application/javascript"))
        pg = ctx.new_page()
        for path, raw in pages.items():
            path.write_text(raw, encoding="utf-8")
            pg.goto(path.as_uri())
            pg.wait_for_function("window.__mermaidDone === true", timeout=120000)
            errors = pg.evaluate("() => document.querySelectorAll('svg[aria-roledescription=error]').length")
            if errors:
                print(f"WARNING: {errors} Mermaid diagram(s) failed in {path.name}", file=sys.stderr)
            pg.evaluate("""() => ['mermaid-loader','mermaid-init'].forEach(id => {
                const e = document.getElementById(id); if (e) e.remove(); })""")
            path.write_text("<!DOCTYPE html>\n" + pg.content(), encoding="utf-8")
            if pdf_source is not None and path == pdf_source:
                PDF_DIR.mkdir(parents=True, exist_ok=True)
                pg.emulate_media(media="print")
                pg.pdf(path=str(PDF_DIR / PDF_NAME), format="A4", print_background=True,
                       margin={"top": "16mm", "bottom": "16mm", "left": "14mm", "right": "14mm"},
                       display_header_footer=True, header_template="<div></div>",
                       footer_template='<div style="font-size:8px;width:100%;text-align:center;color:#8a94a6">'
                                       f'{PROJECT} &middot; Design &middot; page <span class="pageNumber"></span> / '
                                       '<span class="totalPages"></span></div>')
                pg.emulate_media(media="screen")
        browser.close()


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--mermaid-js", default=os.environ.get("MERMAID_JS"))
    ap.add_argument("--no-pdf", action="store_true")
    args = ap.parse_args()

    docs = load_docs()
    if not docs:
        print("no sources found", file=sys.stderr)
        return 1
    SITE.mkdir(parents=True, exist_ok=True)
    for stale in SITE.glob("*.html"):
        stale.unlink()
    site_css, print_css = SITE_CSS.read_text(encoding="utf-8"), PRINT_CSS.read_text(encoding="utf-8")

    index = [{"d": d.num, "t": d.title, "u": d.out} for d in docs]
    index += [{"d": d.num, "t": t, "u": f"{d.out}#{hid}"} for d in docs for _, hid, t in d.toc]
    search_idx = json.dumps(index)

    pages: dict[Path, str] = {}
    pages[SITE / "index.html"] = site_page("Home", landing_body(docs), sidebar(docs, "index.html"), "",
                                           site_css, "home", search_idx)
    for i, d in enumerate(docs):
        prev = docs[i - 1] if i > 0 else None
        next_doc = docs[i + 1] if i + 1 < len(docs) else None
        group = next(g for g, nums in GROUPS if d.num in nums)
        crumb = f'<div class="crumb"><span class="chip acc-{accent(d)}">{group}</span><span>{d.num}</span></div>'
        body = crumb + inline_stacked(d.body, "dark") + pager(prev, next_doc)
        pages[SITE / d.out] = site_page(d.title, body, sidebar(docs, d.out), toc_html(d.toc),
                                        site_css, f"doc acc-{accent(d)}", search_idx)
    combined = SITE / "design-all.html"
    pages[combined] = print_page(docs, print_css)

    render(pages, None if args.no_pdf else combined, args.mermaid_js)
    print(f"built {len(pages)} HTML pages into {SITE}" + ("" if args.no_pdf else f" and {PDF_NAME} into {PDF_DIR}"))
    return 0


if __name__ == "__main__":
    sys.exit(main())
