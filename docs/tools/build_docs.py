#!/usr/bin/env python3
"""Build the turing-efx design set.

docs/design/src/*.md  ->  docs/design/html/*.html  (self-contained)
                      ->  docs/design/pdf/*.pdf
                      ->  docs/design/pdf/turing-efx-design.pdf (combined)

Requirements: pandoc, mermaid-cli (mmdc), a Chromium-based browser.
Environment overrides: CHROME=/path/to/chrome, MMDC=/path/to/mmdc
"""
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DESIGN = ROOT / "docs" / "design"
SRC = DESIGN / "src"
HTML = DESIGN / "html"
PDF = DESIGN / "pdf"
GEN = DESIGN / "diagrams" / "generated"
CSS = Path(__file__).resolve().parent / "design.css"
MERMAID_CFG = Path(__file__).resolve().parent / "mermaid-config.json"

CHROME = os.environ.get("CHROME") or shutil.which("google-chrome") or shutil.which("chromium") or "chrome"
MMDC = os.environ.get("MMDC") or shutil.which("mmdc") or "mmdc"

BLOCK = re.compile(r"```mermaid\n(.*?)```", re.S)


def render_mermaid(doc: str, text: str, tmp: Path) -> str:
    """Replace each mermaid block with an image of the rendered SVG."""
    puppeteer = tmp / "puppeteer.json"
    puppeteer.write_text(json.dumps({"executablePath": CHROME, "args": ["--no-sandbox"]}))

    def repl(m):
        body = m.group(1)
        digest = hashlib.sha1(body.encode()).hexdigest()[:10]
        out = GEN / f"{doc}-{digest}.svg"
        if not out.exists():
            src = tmp / f"{digest}.mmd"
            src.write_text(body)
            subprocess.run([MMDC, "-i", str(src), "-o", str(out), "-c", str(MERMAID_CFG),
                            "-p", str(puppeteer), "-b", "white"], check=True,
                           stdout=subprocess.DEVNULL)
        return f"![](../diagrams/generated/{out.name}){{.diagram}}"

    return BLOCK.sub(repl, text)


def pandoc_html(md: Path, out: Path, title_meta=None):
    args = ["pandoc", str(md), "-o", str(out), "--standalone", "--embed-resources",
            "--css", str(CSS), "--toc", "--toc-depth=2",
            f"--resource-path={SRC}:{DESIGN}"]
    if title_meta:
        args += ["--metadata", f"title={title_meta}"]
    subprocess.run(args, check=True, cwd=SRC)


def chrome_pdf(html: Path, pdf: Path):
    subprocess.run([CHROME, "--headless=new", "--no-sandbox", "--disable-gpu",
                    "--no-pdf-header-footer", f"--print-to-pdf={pdf}", html.as_uri()],
                   check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def main():
    for d in (HTML, PDF, GEN):
        d.mkdir(parents=True, exist_ok=True)
    docs = sorted(SRC.glob("[0-9][0-9]-*.md"))
    with tempfile.TemporaryDirectory() as t:
        tmp = Path(t)
        combined = []
        for md in docs:
            name = md.stem
            text = render_mermaid(name, md.read_text(), tmp)
            pre = tmp / f"{name}.md"
            pre.write_text(text)
            pandoc_html(pre, HTML / f"{name}.html")
            chrome_pdf(HTML / f"{name}.html", PDF / f"{name}.pdf")
            body = re.sub(r"^---\n.*?\n---\n", "", text, flags=re.S)
            title = re.search(r'title:\s*"(.*?)"', md.read_text()).group(1)
            # demote headings so each document becomes a chapter
            body = re.sub(r"^(#+) ", lambda m: "#" + m.group(1) + " ", body, flags=re.M)
            combined.append(f"# {title}\n\n{body}\n")
            print(f"built {name}")
        allmd = tmp / "turing-efx-design.md"
        allmd.write_text("\n\n".join(combined))
        pandoc_html(allmd, HTML / "turing-efx-design.html", "turing-efx · Design Set")
        chrome_pdf(HTML / "turing-efx-design.html", PDF / "turing-efx-design.pdf")
        print("built combined design set")


if __name__ == "__main__":
    sys.exit(main())
