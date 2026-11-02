"""Week 4 / R1 step 2: PDF -> text -> chunks by Điều (Article), split further by Khoản (Clause) when too long.

Usage:  .venv/bin/python research/week4/parse_chunk.py [corpus_dir]
Output: research/week4/out/chunks.jsonl, one JSON per chunk with the same fields as backend `retrieval.Chunk`.

Text comes from poppler `pdftotext` (raw mode), not pypdf: on the Công báo PDFs pypdf splits diacritics
("Đi ều", "t ỷ") and dropped one Article heading; pdftotext does neither.
"""
from __future__ import annotations

import json
import re
import subprocess
import sys
from datetime import date
from pathlib import Path

CORPUS = Path(sys.argv[1] if len(sys.argv) > 1 else
              "/home/anvo/POSTAX/DataLegal/legal_corpus-20261030T021210Z-1-001/legal_corpus")
OUT = Path(__file__).parent / "out" / "chunks.jsonl"

# Document registry (R1 step 1): number, title, file. Effective date is parsed from the text, see `effective_from`.
DOCS = [
    ("68/2026/NĐ-CP", "Nghị định quy định về chính sách thuế và quản lý thuế đối với hộ kinh doanh, cá nhân kinh doanh",
     "A_core/04_68-2026-ND-CP_Chinh-sach-quan-ly-thue-HKD.pdf"),
    ("141/2026/NĐ-CP", "Nghị định sửa đổi, bổ sung Nghị định 68/2026/NĐ-CP (ngưỡng doanh thu 01 tỷ đồng)",
     "A_core/05_141-2026-ND-CP_Sua-ND68-nguong-1-ty.pdf"),
    ("252/2026/NĐ-CP", "Nghị định quy định chi tiết một số điều của Luật Quản lý thuế",
     "A_core/06_252-2026-ND-CP_Chi-tiet-Luat-quan-ly-thue.pdf"),
    ("253/2026/NĐ-CP", "Nghị định quy định chi tiết một số điều của Luật Thuế thu nhập cá nhân",
     "A_core/07_253-2026-ND-CP_Chi-tiet-Luat-thue-TNCN.pdf"),
]

MAX_CHARS = 6000          # ~1500 tokens; AITeamVN/Vietnamese_Embedding takes 2048
ARTICLE_RE = re.compile(r"^Điều (\d+)\.", re.M)
CLAUSE_RE = re.compile(r"^(\d{1,2})\. ", re.M)
DATE_RE = r"ngày (\d{1,2}) tháng (\d{1,2}) năm (\d{4})"


def extract(pdf: Path, layout: bool = False) -> str:
    """Raw mode reads paragraphs best; `-layout` keeps table columns (used for the appendix rate table)."""
    cmd = ["pdftotext"] + (["-layout"] if layout else []) + [str(pdf), "-"]
    text = subprocess.run(cmd, check=True, capture_output=True, text=True).stdout
    lines = []
    for line in text.replace("\f", "\n").splitlines():
        line = line.rstrip()
        if line.lstrip().startswith("CÔNG BÁO/") or re.fullmatch(r"\s*\d{1,3}", line):   # page header / number
            continue
        lines.append(line)
    return re.sub(r"\n{2,}", "\n", "\n".join(lines))


def effective_from(text: str) -> date:
    m = re.search(r"có hiệu lực thi hành (?:kể )?từ " + DATE_RE, text)
    if not m:   # "kể từ ngày ký ban hành" -> signing date in the header
        assert "hiệu lực thi hành kể từ ngày ký" in text, "no effective date found"
        m = re.search(r"Hà Nội, " + DATE_RE, text)
    d, mo, y = (int(x) for x in m.groups())
    return date(y, mo, d)


def split_articles(text: str) -> list[tuple[int, str]]:
    """Return [(article_no, article_text)] from Điều 1 up to the signature block."""
    body_start = ARTICLE_RE.search(text).start()
    sig = re.search(r"^TM\. CHÍNH PHỦ", text[body_start:], re.M)   # signature block ends the body
    body = text[body_start: body_start + sig.start()]
    # Drop chapter/section headings: a "Chương I" / "Mục 1" line and the ALL-CAPS title lines right after it.
    kept, in_title = [], False
    for line in body.splitlines():
        if re.match(r"(Chương|Mục) [IVXLC\d]+\b", line):
            in_title = True
            continue
        if in_title and line.isupper():
            continue
        in_title = False
        kept.append(line)
    parts = ARTICLE_RE.split("\n".join(kept))   # ["", "1", " text", "2", " text", ...]
    arts = [(int(parts[i]), f"Điều {parts[i]}.{parts[i + 1]}".strip()) for i in range(1, len(parts), 2)]
    nums = [n for n, _ in arts]
    assert nums == list(range(1, len(nums) + 1)), f"article numbering gap: {nums}"
    return arts


def appendix_of(layout_text: str) -> str:
    """Text from the first 'Phụ lục' line after the signature block, with layout columns; empty if none."""
    sig = re.search(r"^\s*TM\. CHÍNH PHỦ", layout_text, re.M)
    px = re.search(r"^\s*Phụ lục", layout_text[sig.start():], re.M)
    return layout_text[sig.start() + px.start():].strip() if px else ""


def split_clauses(article: str) -> list[tuple[str | None, str]]:
    """[(clause_label or None, text)]. Splits only when the Article is too long; clauses must be numbered 1,2,3…"""
    if len(article) <= MAX_CHARS:
        return [(None, article)]
    first = re.search(r"^1\. ", article, re.M)
    if not first:
        return [(None, article)]
    heading, rest = article[:first.start()].strip(), article[first.start():]   # heading may wrap over 2 lines
    pieces = CLAUSE_RE.split(rest)   # [intro, "1", text, "2", text, ...]
    clauses, expect = [], 1
    for i in range(1, len(pieces), 2):
        if int(pieces[i]) != expect:   # a wrapped line that happens to start with "N. " -> glue back
            clauses[-1] = (clauses[-1][0], clauses[-1][1] + f"{pieces[i]}. {pieces[i + 1]}")
            continue
        clauses.append((f"Khoản {pieces[i]}", f"{heading}\n{pieces[i]}. {pieces[i + 1]}".strip()))
        expect += 1
    if not clauses:
        return [(None, article)]
    if pieces[0].strip():   # text before clause 1 travels with clause 1
        clauses[0] = (clauses[0][0], f"{heading}\n{pieces[0].strip()}\n{clauses[0][1][len(heading) + 1:]}")
    # shortcut: a single Khoản longer than MAX_CHARS is kept whole; split by Điểm (a), b)…) if the R2 eval needs it
    return clauses


def main() -> None:
    OUT.parent.mkdir(exist_ok=True)
    rows, stats = [], []
    for number, title, rel in DOCS:
        text = extract(CORPUS / rel)
        eff = effective_from(text)
        arts = split_articles(text)
        appendix = appendix_of(extract(CORPUS / rel, layout=True))
        n = 0
        for art_no, art_text in arts:
            for clause, chunk_text in split_clauses(art_text):
                n += 1
                rows.append({"chunk_id": f"{rel[7:9]}-{art_no:03d}-{(clause or 'all').split()[-1]}", "doc_number": number,
                             "doc_title": title, "article": f"Điều {art_no}", "clause": clause,
                             "effective_from": eff.isoformat(), "text": chunk_text})
        if appendix:
            n += 1
            rows.append({"chunk_id": f"{rel[7:9]}-phu-luc", "doc_number": number, "doc_title": title,
                         "article": "Phụ lục", "clause": None, "effective_from": eff.isoformat(), "text": appendix})
        stats.append((number, eff, len(arts), n, max(len(r["text"]) for r in rows if r["doc_number"] == number)))
    with OUT.open("w") as f:
        for r in rows:
            f.write(json.dumps(r, ensure_ascii=False) + "\n")
    for s in stats:
        print("%-16s effective %s  articles %3d  chunks %3d  longest %5d chars" % s)
    # self-check
    assert [s[2] for s in stats] == [19, 5, 76, 71], "article counts changed; re-check the split"
    assert [s[1].isoformat() for s in stats] == ["2026-03-05", "2026-01-01", "2026-07-01", "2026-07-01"]
    assert all(r["text"] and "CÔNG BÁO" not in r["text"] for r in rows)
    print(f"wrote {len(rows)} chunks -> {OUT}")


if __name__ == "__main__":
    main()
