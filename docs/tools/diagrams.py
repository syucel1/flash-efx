#!/usr/bin/env python3
"""Stacked tier diagrams for the turing-efx design set.

Each diagram is described once (tiers of nodes + edges) and rendered with Graphviz
in two palettes:

  docs/design/diagrams/<name>-dark.svg    used by the dark HTML site and the README (dark mode)
  docs/design/diagrams/<name>-light.svg   used by the PDF and the README (light mode)
  docs/design/diagrams/<name>-light.png   raster copy for viewers that do not render SVG

Requires Graphviz `dot` on the PATH.  Usage:  python docs/tools/diagrams.py
"""
from __future__ import annotations

import html
import re
import subprocess
from pathlib import Path

OUT = Path(__file__).resolve().parents[1] / "design" / "diagrams"

# Component kinds -> (fill, stroke, title text, body text) per theme.
KINDS = {
    "dark": {
        "client":  ("#1c2330", "#94a3b8", "#e2e8f0", "#9aa7b8"),
        "gateway": ("#3a2a10", "#f5a524", "#ffe4b5", "#d9b98a"),
        "core":    ("#46192d", "#f472b6", "#fce7f3", "#e3a9c6"),
        "pricing": ("#122c4d", "#60a5fa", "#dbeafe", "#a9c5ec"),
        "human":   ("#0e3a35", "#2dd4bf", "#ccfbf1", "#94d9cc"),
        "post":    ("#12361f", "#4ade80", "#dcfce7", "#9fd8b0"),
        "ref":     ("#2b1d4f", "#a78bfa", "#ede9fe", "#c3b4ef"),
        "msg":     ("#1e2250", "#818cf8", "#e0e7ff", "#b0b8ee"),
        "ext":     ("#151b24", "#64748b", "#cbd5e1", "#8794a7"),
        "store":   ("#2b1d4f", "#a78bfa", "#ede9fe", "#c3b4ef"),
    },
    "light": {
        "client":  ("#f1f5f9", "#64748b", "#1e293b", "#475569"),
        "gateway": ("#fff4e0", "#d97706", "#78350f", "#92400e"),
        "core":    ("#fde9f2", "#db2777", "#831843", "#9d174d"),
        "pricing": ("#e8f1fe", "#2563eb", "#1e3a8a", "#1e40af"),
        "human":   ("#e6fbf7", "#0d9488", "#134e4a", "#115e59"),
        "post":    ("#e9fbef", "#16a34a", "#14532d", "#166534"),
        "ref":     ("#f1ecfe", "#7c3aed", "#4c1d95", "#5b21b6"),
        "msg":     ("#eef0ff", "#4f46e5", "#312e81", "#3730a3"),
        "ext":     ("#f8fafc", "#94a3b8", "#334155", "#64748b"),
        "store":   ("#f1ecfe", "#7c3aed", "#4c1d95", "#5b21b6"),
    },
}

# Edge kinds -> colour per theme, style.
EDGES = {
    "dark":  {"stream": "#a78bfa", "price": "#60a5fa", "deal": "#4ade80", "client": "#f5a524",
              "control": "#94a3b8", "ext": "#64748b", "human": "#2dd4bf", "ref": "#c084fc"},
    "light": {"stream": "#7c3aed", "price": "#2563eb", "deal": "#16a34a", "client": "#d97706",
              "control": "#64748b", "ext": "#94a3b8", "human": "#0d9488", "ref": "#7c3aed"},
}
EDGE_STYLE = {"control": "dashed", "ext": "dashed", "ref": "dashed"}

THEME = {
    "dark":  {"bg": "transparent", "cluster_fill": "#111823", "cluster_line": "#2a3646", "cluster_text": "#9fb0c4",
              "hot_fill": "#1a1220", "hot_line": "#f472b6", "hot_text": "#f9a8d4", "edge_text": "#b6c2d1", "legend": "#7f8ea3"},
    "light": {"bg": "white", "cluster_fill": "#f8fafc", "cluster_line": "#cbd5e1", "cluster_text": "#475569",
              "hot_fill": "#fff5f9", "hot_line": "#db2777", "hot_text": "#9d174d", "edge_text": "#334155", "legend": "#64748b"},
}

FONT = "Inter"


def node_label(title: str, lines: list[str], tcol: str, bcol: str) -> str:
    body = "<br/>".join(html.escape(l) for l in lines)
    t = f'<font color="{tcol}"><b>{html.escape(title)}</b></font>'
    return f'<{t}<br/><font point-size="9.5" color="{bcol}">{body}</font>>' if lines else f"<{t}>"


def dedupe_edge_paths(svg: str) -> str:
    """Graphviz 2.43 sometimes draws one flat edge between clusters as two splines.
    Keep the first path and arrowhead of every edge group."""
    def fix(m: re.Match) -> str:
        g = m.group(0)
        paths = re.findall(r"<path[^>]*/>", g)
        if len(paths) < 2:
            return g
        heads = re.findall(r"<polygon[^>]*/>", g)
        per_path = len(heads) // len(paths)
        for extra in paths[1:]:
            g = g.replace(extra, "", 1)
        for extra in heads[per_path:]:
            g = g.replace(extra, "", 1)
        return g
    return re.sub(r'<g id="edge\d+" class="edge">.*?</g>', fix, svg, flags=re.S)


def render(name: str, spec: dict) -> None:
    """spec["rows"] is a list of rows; each row is a list of tiers (clusters) laid side by side
    on one rank. Rows are stacked top to bottom with an invisible spine."""
    rows = spec.get("rows") or [[t] for t in spec["tiers"]]
    for theme in ("dark", "light"):
        k, e, t = KINDS[theme], EDGES[theme], THEME[theme]
        out = [f'digraph "{name}" {{',
               f'  graph [rankdir=TB, splines={spec.get("splines", "spline")}, '
               f'nodesep={spec.get("nodesep", 0.4)}, ranksep={spec.get("ranksep", 0.7)}, newrank=true, '
               f'bgcolor="{t["bg"]}", pad=0.35, fontname="{FONT}", compound=true];',
               f'  node [shape=box, style="rounded,filled", fontname="{FONT}", fontsize=12.5, penwidth=1.7, margin="0.22,0.1"];',
               f'  edge [fontname="{FONT}", fontsize=10, arrowsize=0.7, penwidth=1.6, fontcolor="{t["edge_text"]}"];']
        ci = 0
        row_nodes = []
        for row in rows:
            ids_in_row = []
            prev_last = None
            for tier in row:
                hot = tier.get("hot", False)
                fill = t["hot_fill"] if hot else t["cluster_fill"]
                line = t["hot_line"] if hot else t["cluster_line"]
                text = t["hot_text"] if hot else t["cluster_text"]
                sub = f' <font point-size="10">{html.escape(tier["note"])}</font>' if tier.get("note") else ""
                out.append(f'  subgraph cluster_{ci} {{ label=<<b>{html.escape(tier["label"])}</b>{sub}>; labeljust=l; '
                           f'fontsize=13; fontcolor="{text}"; style="rounded,filled{",dashed" if tier.get("dashed") else ""}"; '
                           f'fillcolor="{fill}"; color="{line}"; penwidth={2 if hot else 1.2}; margin=16;')
                ci += 1
                for n in tier["nodes"]:
                    nid, title, kind, lines = n[0], n[1], n[2], n[3] if len(n) > 3 else []
                    f, sc, tc, bc = k[kind]
                    shape = ', shape=cylinder' if kind == "store" else ""
                    dash = ',dashed' if kind == "ext" else ""
                    out.append(f'    {nid} [label={node_label(title, lines, tc, bc)}, fillcolor="{f}", color="{sc}"'
                               f'{shape}, style="rounded,filled{dash}"];')
                ids = [n[0] for n in tier["nodes"]]
                if len(ids) > 1:
                    out.append("    {rank=same; " + " ".join(ids) + "}")
                for x, y in zip(ids, ids[1:]):
                    out.append(f"    {x} -> {y} [style=invis, weight=5];")
                out.append("  }")
                pairs = {(ed[0], ed[1]) for ed in spec["edges"]} | {(ed[1], ed[0]) for ed in spec["edges"]}
                if prev_last and (prev_last, ids[0]) not in pairs:
                    out.append(f"  {prev_last} -> {ids[0]} [style=invis, weight=5];")
                prev_last = ids[-1]
                ids_in_row += ids
            if len(row) > 1:
                out.append("  {rank=same; " + " ".join(ids_in_row) + "}")
            row_nodes.append(ids_in_row)
        for a, b in zip(row_nodes, row_nodes[1:]):
            out.append(f"  {a[len(a)//2]} -> {b[len(b)//2]} [style=invis, weight=20];")
        for a, b in spec.get("anchors", []):
            out.append(f"  {a} -> {b} [style=invis, weight=10];")
        tier_of = {n[0]: ti for ti, tier in enumerate(x for r in rows for x in r) for n in tier["nodes"]}
        for ed in spec["edges"]:
            a, b, kind = ed[0], ed[1], ed[2]
            label = ed[3] if len(ed) > 3 else ""
            extra = ed[4] if len(ed) > 4 else ""
            if tier_of.get(a) == tier_of.get(b) and "constraint=false" not in extra:
                extra = (extra + ", constraint=false").strip(", ")
            style = EDGE_STYLE.get(kind, "solid")
            key = "xlabel" if "flat" in extra else "label"
            extra = extra.replace("flat", "").strip(", ")
            lab = f', {key}=" {html.escape(label)} "' if label else ""
            out.append(f'  {a} -> {b} [color="{e[kind]}", style={style}{lab}{", " + extra if extra else ""}];')
        if spec.get("legend"):
            out.append(f'  legend [shape=plaintext, style="", label=<<font color="{t["legend"]}" point-size="10">'
                       + "<br/>".join(html.escape(l) for l in spec["legend"]) + '</font>>];')
            last = row_nodes[-1]
            out.append(f'  {last[len(last)//2]} -> legend [style=invis];')
        out.append("}")
        dot = "\n".join(out)
        svg = subprocess.run(["dot", "-Tsvg"], input=dot.encode(), check=True, capture_output=True).stdout.decode()
        svg_path = OUT / f"{name}-{theme}.svg"
        svg_path.write_text(dedupe_edge_paths(svg))
        if theme == "light":
            (OUT / f"{name}.dot").write_text(dot)
            # raster copy from the cleaned SVG (rsvg-convert), falling back to dot
            try:
                subprocess.run(["rsvg-convert", "-z", "2", "-b", "white", "-o", str(OUT / f"{name}-light.png"), str(svg_path)], check=True)
            except (OSError, subprocess.CalledProcessError):
                subprocess.run(["dot", "-Tpng", "-Gdpi=144", "-o", str(OUT / f"{name}-light.png")], input=dot.encode(), check=True)
    print(f"diagram {name}")


# --------------------------------------------------------------------------- stacked layout engine
# Used for the pipeline diagrams, where every tier must read left to right (or right to
# left for a snake) and tiers must stack strictly top to bottom.

PAGE_BG = {"dark": "#0f141c", "light": "#ffffff"}


def _tw(text: str, size: float, bold: bool = False) -> float:
    return len(text) * size * (0.60 if bold else 0.55)


def render_stack(name: str, spec: dict) -> None:
    W = spec.get("width", 900)
    margin, band_pad, gap_x, tier_gap = 24, 22, 56, spec.get("tier_gap", 58)
    title_size, body_size, line_h = 14, 11.5, 15.5
    tiers = spec["tiers"]
    def tier_widths(tier):
        ws = []
        for n in tier["nodes"]:
            lines = n[3] if len(n) > 3 else []
            ws.append(max(max([_tw(n[1], title_size, True)] + [_tw(l, body_size) for l in lines]) + 34, spec.get("min_node", 150)))
        return ws
    need = max(sum(tier_widths(t)) + gap_x * (len(t["nodes"]) - 1) for t in tiers) + 2 * margin + 48
    W = max(W, int(need))
    # ---- layout
    nodes, bands, y = {}, [], 16
    for ti, tier in enumerate(tiers):
        nh = max(30 + line_h * len(n[3] if len(n) > 3 else []) for n in tier["nodes"])
        widths = tier_widths(tier)
        total = sum(widths) + gap_x * (len(widths) - 1)
        x = (W - total) / 2
        top = y + 38
        for n, w in zip(tier["nodes"], widths):
            nodes[n[0]] = {"x": x, "y": top, "w": w, "h": nh, "tier": ti, "n": n}
            x += w + gap_x
        ids_t = [n[0] for n in tier["nodes"]]
        has_arc = any(ed[0] in ids_t and ed[1] in ids_t and abs(ids_t.index(ed[0]) - ids_t.index(ed[1])) > 1 for ed in spec["edges"])
        bh = 38 + nh + band_pad + (22 if has_arc else 0)
        bands.append({"y": y, "h": bh, "tier": tier})
        y += bh + tier_gap
    H = y - tier_gap + 16
    for theme in ("dark", "light"):
        k, ec, th = KINDS[theme], EDGES[theme], THEME[theme]
        bg = PAGE_BG[theme]
        o = [f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H}" width="{W}" height="{H}" '
             f'font-family="Inter, Segoe UI, Helvetica, Arial, sans-serif">']
        if theme == "light":
            o.append(f'<rect width="{W}" height="{H}" fill="#ffffff"/>')
        o.append("<defs>")
        for kind, col in ec.items():
            o.append(f'<marker id="a-{kind}" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" '
                     f'orient="auto-start-reverse"><path d="M0 0L10 5L0 10z" fill="{col}"/></marker>')
        o.append("</defs>")
        # bands
        for b in bands:
            t = b["tier"]
            hot = t.get("hot")
            fill = th["hot_fill"] if hot else th["cluster_fill"]
            line = th["hot_line"] if hot else th["cluster_line"]
            txt = th["hot_text"] if hot else th["cluster_text"]
            dash = ' stroke-dasharray="6 5"' if t.get("dashed") else ""
            o.append(f'<rect x="{margin}" y="{b["y"]}" width="{W - 2 * margin}" height="{b["h"]}" rx="14" fill="{fill}" '
                     f'stroke="{line}" stroke-width="{1.8 if hot else 1.2}"{dash}/>')
            note = f'<tspan font-weight="400" font-size="11.5" dx="8">{html.escape(t["note"])}</tspan>' if t.get("note") else ""
            o.append(f'<text x="{margin + 16}" y="{b["y"] + 24}" font-size="13.5" font-weight="650" fill="{txt}">'
                     f'{html.escape(t["label"])}{note}</text>')
        # edges (drawn before nodes so nodes sit on top)
        labels = []
        out_count, in_count = {}, {}
        for ed in spec["edges"]:
            out_count[ed[0]] = out_count.get(ed[0], 0) + 1
            in_count[ed[1]] = in_count.get(ed[1], 0) + 1
        out_i, in_i = {}, {}
        for ed in spec["edges"]:
            a, b, kind = nodes[ed[0]], nodes[ed[1]], ed[2]
            label = ed[3] if len(ed) > 3 else ""
            opts = ed[4] if len(ed) > 4 else ""
            col = ec[kind]
            dash = ' stroke-dasharray="6 4"' if kind in EDGE_STYLE else ""
            both = ' marker-start="url(#a-%s)"' % kind if "both" in opts else ""
            path, lx, ly, anchor = "", 0, 0, "start"
            def spread(node, idx, cnt):
                return node["x"] + node["w"] * (idx + 1) / (cnt + 1)
            if a["tier"] == b["tier"]:
                ay = a["y"] + a["h"] / 2
                idx = list(tiers[a["tier"]]["nodes"]).index(a["n"])
                jdx = list(tiers[a["tier"]]["nodes"]).index(b["n"])
                if abs(idx - jdx) == 1:
                    if a["x"] < b["x"]:
                        x1, x2 = a["x"] + a["w"], b["x"]
                    else:
                        x1, x2 = a["x"], b["x"] + b["w"]
                    path = f"M{x1:.1f} {ay:.1f} L{x2 - (2 if x2 > x1 else -2):.1f} {ay:.1f}"
                    lx, ly, anchor = (x1 + x2) / 2, ay - 7, "middle"
                else:  # arc below the row, inside the band
                    x1, x2 = a["x"] + a["w"] / 2, b["x"] + b["w"] / 2
                    yb = a["y"] + a["h"]
                    dip = band_pad + 6
                    path = f"M{x1:.1f} {yb:.1f} C{x1:.1f} {yb + dip + 14:.1f} {x2:.1f} {yb + dip + 14:.1f} {x2:.1f} {yb + 2:.1f}"
                    lx, ly, anchor = (x1 + x2) / 2, yb + dip + 2, "middle"
            elif abs(a["tier"] - b["tier"]) == 1:
                down = b["tier"] > a["tier"]
                oi = out_i.get(ed[0], 0); out_i[ed[0]] = oi + 1
                ii = in_i.get(ed[1], 0); in_i[ed[1]] = ii + 1
                x1 = spread(a, oi, out_count[ed[0]]) if out_count[ed[0]] > 1 else a["x"] + a["w"] / 2
                x2 = spread(b, ii, in_count[ed[1]]) if in_count[ed[1]] > 1 else b["x"] + b["w"] / 2
                y1 = a["y"] + a["h"] if down else a["y"]
                y2 = b["y"] - 2 if down else b["y"] + b["h"] + 2
                my = (y1 + y2) / 2
                path = f"M{x1:.1f} {y1:.1f} C{x1:.1f} {my:.1f} {x2:.1f} {my:.1f} {x2:.1f} {y2:.1f}"
                lx, ly = (x1 + x2) / 2 + 8, my + 4
            else:  # skip tiers: drop into the gap, run down the side margin, enter the target from above
                left = (a["x"] + a["w"] / 2 + b["x"] + b["w"] / 2) / 2 < W / 2
                side = margin / 2 if left else W - margin / 2
                down = b["tier"] > a["tier"]
                ba, bb = bands[a["tier"]], bands[b["tier"]]
                x1, x2 = a["x"] + a["w"] / 2, b["x"] + b["w"] / 2
                if down:
                    y1 = a["y"] + a["h"]
                    g1 = ba["y"] + ba["h"] + tier_gap / 2
                    g2 = bb["y"] - tier_gap / 2 + 8
                    y2 = b["y"] - 2
                else:
                    y1 = a["y"]
                    g1 = ba["y"] - tier_gap / 2 + 8
                    g2 = bb["y"] + bb["h"] + tier_gap / 2
                    y2 = b["y"] + b["h"] + 2
                path = f"M{x1:.1f} {y1:.1f} V{g1:.1f} H{side:.1f} V{g2:.1f} H{x2:.1f} V{y2:.1f}"
                lx, ly, anchor = side + (5 if left else -5), (g1 + g2) / 2, "middle"
                if label:
                    labels.append((lx + (8 if left else -8), ly, label, col, anchor, True))
                    label = ""
            o.append(f'<path d="{path}" fill="none" stroke="{col}" stroke-width="1.7"{dash} '
                     f'marker-end="url(#a-{kind})"{both}/>')
            if label:
                labels.append((lx, ly, label, col, anchor, False))
        # nodes
        for nid, nd in nodes.items():
            n = nd["n"]
            kind = n[2]
            f, sc, tc, bc = k[kind]
            lines = n[3] if len(n) > 3 else []
            dash = ' stroke-dasharray="5 4"' if kind == "ext" else ""
            x, y0, w, h = nd["x"], nd["y"], nd["w"], nd["h"]
            if kind == "store":
                o.append(f'<path d="M{x} {y0 + 8} a{w / 2} 8 0 0 1 {w} 0 v{h - 16} a{w / 2} 8 0 0 1 {-w} 0 z" fill="{f}" stroke="{sc}" stroke-width="1.7"/>'
                         f'<path d="M{x} {y0 + 8} a{w / 2} 8 0 0 0 {w} 0" fill="none" stroke="{sc}" stroke-width="1.2"/>')
            else:
                o.append(f'<rect x="{x:.1f}" y="{y0:.1f}" width="{w:.1f}" height="{h:.1f}" rx="10" fill="{f}" stroke="{sc}" stroke-width="1.7"{dash}/>')
            block = 18 + line_h * len(lines)
            ty = y0 + (h - block) / 2 + 14
            o.append(f'<text x="{x + w / 2:.1f}" y="{ty:.1f}" text-anchor="middle" font-size="{title_size}" font-weight="650" fill="{tc}">{html.escape(n[1])}</text>')
            for i, l in enumerate(lines):
                o.append(f'<text x="{x + w / 2:.1f}" y="{ty + 17 + i * line_h:.1f}" text-anchor="middle" font-size="{body_size}" fill="{bc}">{html.escape(l)}</text>')
        # labels last, with a halo so they stay readable over lines
        for lx, ly, text, col, anchor, vertical in labels:
            halo = bg
            if vertical:
                o.append(f'<text x="{lx:.1f}" y="{ly:.1f}" font-size="11" fill="{th["edge_text"]}" text-anchor="middle" '
                         f'transform="rotate(-90 {lx:.1f} {ly:.1f})" stroke="{halo}" stroke-width="4" paint-order="stroke">{html.escape(text)}</text>')
            else:
                o.append(f'<text x="{lx:.1f}" y="{ly:.1f}" font-size="11" fill="{th["edge_text"]}" text-anchor="{anchor}" '
                         f'stroke="{halo}" stroke-width="4" paint-order="stroke">{html.escape(text)}</text>')
        if spec.get("legend"):
            pass
        o.append("</svg>")
        svg = "\n".join(o)
        path = OUT / f"{name}-{theme}.svg"
        path.write_text(svg)
        if theme == "light":
            subprocess.run(["rsvg-convert", "-z", "2", "-b", "white", "-o", str(OUT / f"{name}-light.png"), str(path)], check=True)
    print(f"diagram {name}")


# --------------------------------------------------------------------------- diagrams

ARCHITECTURE = {
    "ranksep": 0.8,
    "rows": [
        [{"label": "Upstream", "note": "other repositories, not built here", "dashed": True, "nodes": [
            ("BROKER", "Broker curve feed", "ext", ["forward mid points"]),
            ("QUANT", "Quant & aggregation repo", "ext", ["core ladder per pair"]),
            ("HEDGE", "Hedging repo", "ext", ["exposure · auto-hedger", "skew signals"]),
        ]}],
        [{"label": "Pricing inputs", "nodes": [
            ("FCC", "forward-curve-console", "pricing", ["forward desk UI", "overrides · skews · turns"]),
            ("FCE", "forward-curve-engine", "pricing", ["blend · interpolate · turns", "bid/ask points per tenor"]),
            ("SRC", "spot-rate-composer", "pricing", ["platform entry point", "core ladder + hedge skew", "+ spot desk controls"]),
        ]}],
        [{"label": "Reference", "nodes": [
            ("RCC", "reference-config-console", "ref", ["onboarding · spreading", "limits · trading controls"]),
            ("RCS", "reference-config-service", "ref", ["clients · channels · profiles", "limits · switches · roster"]),
         ]},
         {"label": "Market-making core", "note": "latency critical · single writer", "hot": True, "nodes": [
            ("DE", "deal-engine", "core", ["order intake", "vetting lanes · hold window", "accept / reject"]),
            ("QE", "quote-engine", "core", ["band → distribution graph", "safety gate · quote ring cache", "intake · routing · dispatch"]),
         ]},
         {"label": "Dealer intervention", "nodes": [
            ("DIS", "dealer-intervention-service", "human", ["tickets · desk roster", "dealer prices & decisions"]),
            ("DIC", "dealer-intervention-console", "human", ["claim · price · pass", "RFQ watch · blotter"]),
         ]}],
        [{"label": "Post-trade", "nodes": [
            ("DCS", "deal-capture-service", "post", ["deal journal · deal document", "settlement hand-off", "deal stream"]),
         ]},
         {"label": "Distribution", "nodes": [
            ("FIXG", "fix-client-gateway", "gateway", ["direct FIX sessions", "stream · RFQ · orders"]),
            ("PORT", "client-portal-gateway", "gateway", ["bank's own portal UI", "WebSocket"]),
            ("VEN", "venue-api-gateway", "gateway", ["hosted venues · multi-dealer", "one adapter per venue"]),
         ]}],
        [{"label": "Downstream", "dashed": True, "nodes": [
            ("SET", "Settlement & back office", "ext", ["other team"]),
         ]},
         {"label": "Clients", "dashed": True, "nodes": [
            ("C1", "FIX API clients", "client"), ("C2", "Portal users", "client"), ("C3", "Venue & platform users", "client"),
         ]}],
        [{"label": "common", "note": "shared by every component", "nodes": [
            ("CON", "conduit", "msg", ["stream · keyed state · request/reply", "Chronicle Queue / Map → Aeron"]),
            ("DOM", "domain · codec · chrono", "msg", ["ladders · quotes · orders · deals", "flyweight codecs · replay clock"]),
            ("RDC", "refdata-client", "ref", ["snapshot + deltas", "in every component"]),
            ("KIT", "gateway-kit · testkit", "msg", ["sessions · throttles", "scripted clients · replay"]),
        ]}],
    ],
    "edges": [
        ("BROKER", "FCE", "price", "curve points"), ("QUANT", "SRC", "price", "core ladder"), ("HEDGE", "SRC", "price", "skew signals"),
        ("FCC", "FCE", "control", "desk inputs"),
        ("FCE", "QE", "price", "forward points"), ("SRC", "QE", "price", "spot ladder"),
        ("DE", "QE", "stream", "orders ⇄ quotes", "dir=both"),
        ("RCC", "RCS", "control", "edits"), ("RCS", "DE", "ref", "", "constraint=false"),
        ("QE", "DIS", "human", "", "dir=both, constraint=false"), ("DIS", "DIC", "human", "", "dir=both"),
        ("DE", "DCS", "deal", "accepted deals"),
        ("QE", "FIXG", "client", "quotes"), ("QE", "PORT", "client", "quotes"), ("QE", "VEN", "client", "quotes"),
        ("FIXG", "C1", "client", "FIX", "dir=both"), ("PORT", "C2", "client", "wss", "dir=both"), ("VEN", "C3", "client", "venue API", "dir=both"),
        ("DCS", "SET", "deal", "deal documents"),
    ],
    "anchors": [("FCC", "RCC"), ("FCC", "RCS"), ("SRC", "DIS"), ("SRC", "DIC"), ("RCS", "DCS"), ("DIC", "VEN")],
    "legend": ["blue = prices · pink = market-making core · amber = client traffic · green = deals",
               "teal = tickets and dealer events · purple dashed = config snapshots and deltas (sent to every component)",
               "grey dashed = other repositories",
               "the hedging repo also subscribes to the deal stream from deal-capture-service",
               "every arrow is a conduit channel: Chronicle Queue / Map in phase 1, Aeron in phase 2"],
}

PRICE_PATH = {
    "tiers": [
        {"label": "Pricing inputs", "nodes": [
            ("SL", "spot ladder", "pricing", ["from spot-rate-composer"]),
            ("FP", "forward points", "pricing", ["from forward-curve-engine"]),
            ("SUB", "ladder subscriptions", "core", ["from request intake"]),
        ]},
        {"label": "Band graph", "note": "one per pair · batch fenced", "hot": True, "nodes": [
            ("BR", "BandRouter", "core", ["copy ladder · mid anchor"]),
            ("BL", "Band lanes", "core", ["SpreadScaler · BandSkew · InsideMarketFloor", "WideningOverlay · HalfSpreadBalancer",
                                          "PullOverlay · AvailabilityDecay · TickAligner"]),
            ("BE", "BandEmitter", "core", ["liveness · duplicate window"]),
        ]},
        {"label": "Distribution graph", "note": "one per channel and pair", "hot": True, "nodes": [
            ("SG", "SafetyGate", "core", ["crossed · spread · mid · age", "tick alignment"]),
            ("FC", "ForwardComposer", "core", ["outright / swap legs"]),
            ("AI", "AmountInterpolator", "core", ["exact subscribed amounts"]),
            ("PC", "ProfileCutter", "core", ["channel size-ladder rungs"]),
        ]},
        {"label": "Quote handling", "nodes": [
            ("CLS", "FlowClassifier", "core", ["RFQ or stream"]),
            ("QK", "Quote builder", "core", ["quote key", "indicative RFQ → dealer"]),
            ("RC", "QuoteRingCache", "store", ["1024 slots", "per channel + instrument"]),
        ]},
        {"label": "Dispatch", "nodes": [
            ("FAN", "QuoteFanout", "core", ["per gateway"]),
            ("OG", "Outbound guards", "core", ["message rate · open quotes", "net amount · price vs mid"]),
            ("DC", "DispatchContext", "core", ["bulk quote · crossed check"]),
        ]},
        {"label": "Distribution", "nodes": [
            ("G1", "fix-client-gateway", "gateway"), ("G2", "client-portal-gateway", "gateway"), ("G3", "venue-api-gateway", "gateway"),
        ]},
    ],
    "edges": [
        ("SL", "BR", "price", "spot ladder"), ("BR", "BL", "price"), ("BL", "BE", "price"),
        ("BE", "PC", "price", "band ladder"), ("PC", "AI", "price"), ("AI", "FC", "price"), ("FC", "SG", "price"),
        ("FP", "FC", "price", "forward points"), ("SUB", "AI", "control", "amounts"),
        ("SG", "CLS", "price", "client ladder"), ("CLS", "QK", "price"), ("QK", "RC", "price"),
        ("RC", "DC", "price", "quote"), ("DC", "OG", "price"), ("OG", "FAN", "price"),
        ("FAN", "G1", "client"), ("FAN", "G2", "client"), ("FAN", "G3", "client"),
    ],
}

DEAL_PATH = {
    "tiers": [
        {"label": "Distribution", "nodes": [
            ("G1", "fix-client-gateway", "gateway"), ("G2", "client-portal-gateway", "gateway"), ("G3", "venue-api-gateway", "gateway"),
        ]},
        {"label": "Order intake", "nodes": [
            ("TR", "InboundOrderTranslator", "core", ["per message type"]),
            ("OI", "OrderIntake", "core", ["order key · PENDING_NEW"]),
            ("QL", "Quote lookup", "store", ["by quote key · limit · latest"]),
        ]},
        {"label": "Vetting lanes", "note": "account affinity · one thread per lane", "hot": True, "nodes": [
            ("LANES", "4 vetting lanes", "core", ["ring buffer + thread each", "a client's deals stay in order"]),
            ("LD", "LaneDispatcher", "core", ["account's lane, else least busy"]),
        ]},
        {"label": "Vetting pipeline", "hot": True, "nodes": [
            ("PRE", "Pre-hold rules", "core", ["switches · entitlement · throttle", "successor quote · credit", "flow limit · mid distance · expiry"]),
            ("HOLD", "Hold window", "core", ["streaming only", "post-hold price + validity"]),
            ("POST", "Post-acceptance", "core", ["new deal · covering dealer", "exposure recheck", "accept / reject"]),
        ]},
        {"label": "Outcomes", "nodes": [
            ("AUD", "Audit + RFQ close", "msg", ["full vetting context", "request teardown"]),
            ("ACK", "Client FILL / REJECT", "gateway", ["via the gateway"]),
            ("DCS", "deal-capture-service", "post", ["journal · deal document"]),
        ]},
        {"label": "Downstream", "note": "other teams", "dashed": True, "nodes": [
            ("SET", "Settlement hand-off", "ext", ["durable queue"]),
            ("HED", "Hedging repo", "ext", ["deal stream"]),
        ]},
    ],
    "edges": [
        ("G1", "TR", "client", "orders"), ("G2", "TR", "client"), ("G3", "TR", "client"),
        ("TR", "OI", "stream"), ("OI", "QL", "stream"),
        ("QL", "LD", "stream", "vetting request"), ("LD", "LANES", "stream"),
        ("LANES", "PRE", "stream"), ("PRE", "HOLD", "stream", "stream"), ("HOLD", "POST", "stream"),
        ("PRE", "POST", "stream", "RFQ: no hold"),
        ("POST", "AUD", "stream"), ("POST", "ACK", "client"), ("POST", "DCS", "deal", "accepted"),
        ("DCS", "SET", "deal", "deal document"), ("DCS", "HED", "deal", "deal stream"),
    ],
}

DEALER = {
    "tiers": [
        {"label": "market-making-core", "hot": True, "nodes": [
            ("RD", "RouteDecider", "core", ["dealer-routed RFQ", "after hand-off window"]),
            ("TB", "TicketBuilder", "core", ["pre-filled from ladder", "TicketRegistry"]),
            ("DEP", "DealerEventProcessor", "core", ["claim · price · pass", "withdraw · confirm"]),
            ("DE", "deal-engine", "core", ["confirm / decline", "as external event"]),
        ]},
        {"label": "dealer-intervention-service", "nodes": [
            ("TI", "TicketInbox", "human"),
            ("ROS", "DeskRoster", "human", ["pair · product · region"]),
            ("OFF", "TicketOffer", "human", ["offer timeout"]),
            ("HUB", "ConsoleSessionHub", "human", ["logged-in dealers"]),
            ("ACT", "DealerActionHandler", "human", ["prices → fast stream", "state → event stream"]),
        ]},
        {"label": "dealer-intervention-console", "nodes": [
            ("RW", "RFQ watch", "human", ["every in-flight RFQ"]),
            ("TL", "Ticket list", "human", ["offers + timers"]),
            ("PT", "Pricing ticket", "human", ["price · re-price", "withdraw · confirm"]),
            ("BLT", "Deal blotter", "human", ["completed + rejects"]),
        ]},
        {"label": "Reference", "nodes": [
            ("RCS", "reference-config-service", "ref", ["desk roster · timeouts"]),
        ]},
    ],
    "edges": [
        ("RD", "TB", "human"), ("TB", "TI", "human", "ticket"),
        ("TI", "ROS", "human"), ("ROS", "OFF", "human"), ("OFF", "HUB", "human"), ("HUB", "ACT", "human"),
        ("HUB", "TL", "human", "offers", "both"), ("PT", "HUB", "human", "actions"),
        ("ACT", "DEP", "human", "dealer events"), ("DEP", "DE", "stream"),
        ("RCS", "ROS", "ref", "roster"),
    ],
}

BOUNDARIES = {
    "tiers": [
        {"label": "turing-efx-quant", "note": "quant team", "dashed": True, "nodes": [
            ("AGG", "Aggregation & market data", "ext"), ("QM", "Quant pricing models", "ext"), ("CR", "Cross-rate construction", "ext"),
        ]},
        {"label": "turing-efx", "note": "this repository · core e-trading team", "hot": True, "nodes": [
            ("IN", "Pricing inputs", "pricing", ["spot-rate-composer", "forward-curve-engine + console"]),
            ("MMC", "market-making-core", "core", ["quote-engine", "deal-engine"]),
            ("HUM", "Dealer intervention", "human", ["service + console"]),
            ("PT", "Post-trade & reference", "post", ["deal-capture-service", "reference-config + console"]),
            ("GW", "Distribution", "gateway", ["fix · portal · venue", "gateways"]),
        ]},
        {"label": "turing-efx-hedging", "note": "hedging team", "dashed": True, "nodes": [
            ("AH", "Auto-hedger", "ext"), ("HM", "Hedge model", "ext"), ("EXP", "Exposure server", "ext"),
        ]},
        {"label": "Settlement & back office", "note": "operations technology", "dashed": True, "nodes": [
            ("SET", "Settlement systems", "ext", ["consume deal documents"]),
        ]},
    ],
    "edges": [
        ("QM", "IN", "price", "core ladder"), ("AH", "IN", "price", "skew signals"),
        ("PT", "EXP", "deal", "deal stream"), ("PT", "SET", "deal", "deal documents"),
    ],
    "width": 1240,
}


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    render("architecture", ARCHITECTURE)
    render_stack("price-path", PRICE_PATH)
    render_stack("deal-path", DEAL_PATH)
    render_stack("dealer-intervention", DEALER)
    render_stack("repository-boundaries", BOUNDARIES)


if __name__ == "__main__":
    main()
