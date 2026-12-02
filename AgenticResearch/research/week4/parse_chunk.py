"""Week 4 / R1 step 2: PDF -> text -> chunks by Điều (Article), split further by Khoản (Clause) when too long.

Usage:  .venv/bin/python research/week4/parse_chunk.py [corpus_dir]
Output: research/week4/out/chunks.jsonl, one JSON per chunk; `ordinal` is the chunk's position in its document.

Text comes from poppler `pdftotext` (raw mode), not pypdf: on the Công báo PDFs pypdf splits diacritics
("Đi ều", "t ỷ") and dropped one Article heading; pdftotext does neither.
"""
from __future__ import annotations

import json
import re
import subprocess
import sys
from pathlib import Path

CORPUS = Path(sys.argv[1] if __name__ == "__main__" and len(sys.argv) > 1 else  # imported: default corpus
              "/home/anvo/POSTAX/DataLegal/legal_corpus-20261030T021210Z-1-001/legal_corpus")
OUT = Path(__file__).parent / "out" / "chunks.jsonl"

# Registry: every document in force that has a text source. Left out: scans with no text source yet (22 TT 89,
# 23 TT 90, 25 NĐ 174/2016) and history/28 (117/2025, expired 01/7/2026). The scans 10, 13, 14, 21/21b are
# replaced by files in text_sources/: Công báo text-layer PDFs, two consolidated texts rebuilt from their official
# sources by consolidate.py (*_DUNG-LAI.txt), and two short resolutions typed from the page images (*_GO-TAY.txt). Effective dates are read by hand from each document's own
# "Hiệu lực thi hành" article; consolidated texts (VBHN) use the base law's date from their header.
# effective_to is exclusive (first day no longer in force). `appendices` lists the Phụ lục labels worth
# indexing ("" = a single unnumbered Phụ lục); blank forms and templates are skipped.
# (file, number, title, effective_from, effective_to, appendices, expected article count)
DOCS = [
    ("A_core/01_114-VBHN-VPQH_Luat-thue-GTGT-hop-nhat.pdf", "114/VBHN-VPQH",
     "Luật Thuế giá trị gia tăng (văn bản hợp nhất)", "2025-07-01", None, (), 18),
    ("A_core/02_112-VBHN-VPQH_Luat-thue-TNCN-hop-nhat.pdf", "112/VBHN-VPQH",
     "Luật Thuế thu nhập cá nhân (văn bản hợp nhất)", "2026-07-01", None, (), 29),
    ("A_core/03_162-2026-VBHN-LQ-VPQH_Luat-quan-ly-thue-hop-nhat.pdf", "162/2026/VBHN-LQ-VPQH",
     "Luật Quản lý thuế (văn bản hợp nhất)", "2026-07-01", None, (), 53),
    ("A_core/04_68-2026-ND-CP_Chinh-sach-quan-ly-thue-HKD.pdf", "68/2026/NĐ-CP",
     "Nghị định quy định về chính sách thuế và quản lý thuế đối với hộ kinh doanh, cá nhân kinh doanh",
     "2026-03-05", None, (), 19),
    ("A_core/05_141-2026-ND-CP_Sua-ND68-nguong-1-ty.pdf", "141/2026/NĐ-CP",
     "Nghị định sửa đổi, bổ sung Nghị định 68/2026/NĐ-CP (ngưỡng doanh thu 01 tỷ đồng)", "2026-01-01", None, (), 5),
    ("A_core/06_252-2026-ND-CP_Chi-tiet-Luat-quan-ly-thue.pdf", "252/2026/NĐ-CP",
     "Nghị định quy định chi tiết Luật Quản lý thuế", "2026-07-01", None, (), 76),
    ("A_core/07_253-2026-ND-CP_Chi-tiet-Luat-thue-TNCN.pdf", "253/2026/NĐ-CP",
     "Nghị định quy định chi tiết Luật Thuế thu nhập cá nhân", "2026-07-01", None, ("",), 71),
    ("A_core/08_254-2026-ND-CP_Hoa-don-chung-tu-dien-tu.pdf", "254/2026/NĐ-CP",
     "Nghị định quy định chi tiết Luật Quản lý thuế về hóa đơn, chứng từ điện tử", "2026-07-01", None, ("",), 45),
    ("A_core/09_198-2025-QH15_NQ-phat-trien-kinh-te-tu-nhan.pdf", "198/2025/QH15",
     "Nghị quyết về một số cơ chế, chính sách đặc biệt phát triển kinh tế tư nhân", "2025-05-17", None, (), 17),
    ("A_core/11_174-2025-ND-CP_Giam-thue-GTGT.pdf", "174/2025/NĐ-CP",
     "Nghị định quy định chính sách giảm thuế giá trị gia tăng theo Nghị quyết 204/2025/QH15",
     "2025-07-01", "2027-01-01", ("I", "II"), 2),
    ("A_core/12_18-VBHN-BTC_ND-chi-tiet-Luat-GTGT-hop-nhat.pdf", "18/VBHN-BTC",
     "Nghị định quy định chi tiết Luật Thuế giá trị gia tăng (văn bản hợp nhất)", "2025-07-01", None, (), 40),
    ("A_core/15_29-2026-VBHN-ND-BTC_Dang-ky-doanh-nghiep-HKD.pdf", "29/2026/VBHN-NĐ-BTC",
     "Nghị định về đăng ký doanh nghiệp (văn bản hợp nhất)", "2025-07-01", None, (), 124),
    ("A_core/16_362-2025-ND-CP_Chi-tiet-Luat-phi-le-phi.pdf", "362/2025/NĐ-CP",
     "Nghị định quy định chi tiết Luật Phí và lệ phí", "2026-01-01", None, (), 7),
    ("A_core/17_20-2026-ND-CP_Huong-dan-NQ198.pdf", "20/2026/NĐ-CP",
     "Nghị định hướng dẫn Nghị quyết 198/2025/QH15 về phát triển kinh tế tư nhân", "2026-01-15", None, (), 17),
    ("A_core/18_41-VBHN-VPQH_Luat-ke-toan-hop-nhat.pdf", "41/VBHN-VPQH",
     "Luật Kế toán (văn bản hợp nhất)", "2017-01-01", None, (), 75),
    ("A_core/19_21-VBHN-NHNN_Tai-khoan-thanh-toan-hop-nhat.pdf", "21/VBHN-NHNN",
     "Thông tư quy định việc mở và sử dụng tài khoản thanh toán (văn bản hợp nhất)", "2024-07-01", None, (), 26),
    ("B_support/20_245-2026-ND-CP_Gia-han-nop-thue-2026.pdf", "245/2026/NĐ-CP",
     "Nghị định gia hạn thời hạn nộp thuế giá trị gia tăng, thu nhập doanh nghiệp, thu nhập cá nhân "
     "và tiền thuê đất năm 2026", "2026-06-27", "2026-12-31", ("I",), 5),
    ("B_support/22b_QD-2551-BTC_Dinh-chinh-TT89.pdf", "2551/QĐ-BTC",
     "Quyết định đính chính Thông tư 89/2026/TT-BTC", "2026-09-15", None, (), 4),
    ("B_support/24_91-2026-TT-BTC_Hoa-don-chung-tu-dien-tu.pdf", "91/2026/TT-BTC",
     "Thông tư hướng dẫn về hóa đơn, chứng từ điện tử", "2026-07-01", None, ("I", "II"), 25),
    ("B_support/26_152-2025-TT-BTC_Ke-toan-HKD.pdf", "152/2025/TT-BTC",
     "Thông tư hướng dẫn kế toán cho hộ kinh doanh, cá nhân kinh doanh", "2026-01-01", None, (), 8),
    ("B_support/27_69-2025-TT-BTC_Huong-dan-Luat-GTGT.pdf", "69/2025/TT-BTC",
     "Thông tư quy định chi tiết Luật Thuế giá trị gia tăng và hướng dẫn Nghị định 181/2025/NĐ-CP",
     "2025-07-01", None, ("I",), 10),
    # Added 2026-11-29 (text sources instead of OCR; see text_sources/README.md)
    ("text_sources/43-2026-QH16_NQ-giam-thue-TNCN-TNDN_GO-TAY.txt", "43/2026/QH16",
     "Nghị quyết về giảm thuế thu nhập cá nhân, thuế thu nhập doanh nghiệp đối với cá nhân và doanh nghiệp",
     "2026-08-24", None, (), 2),
    ("text_sources/398-2026-ND-CP_Huong-dan-NQ43-giam-30-TNCN_CONGBAO.pdf", "398/2026/NĐ-CP",
     "Nghị định quy định chi tiết Nghị quyết 43/2026/QH16 về giảm thuế thu nhập cá nhân, thuế thu nhập doanh "
     "nghiệp đối với cá nhân và doanh nghiệp", "2026-10-29", None, (), 5),
    ("text_sources/204-2025-QH15_NQ-giam-thue-GTGT_GO-TAY.txt", "204/2025/QH15",
     "Nghị quyết về giảm thuế giá trị gia tăng", "2025-07-01", "2027-01-01", (), 2),
    ("text_sources/24-2026-VBHN-TT-BTC_DUNG-LAI.txt", "24/2026/VBHN-TT-BTC",
     "Thông tư quy định về hồ sơ, thủ tục quản lý thuế đối với hộ kinh doanh, cá nhân kinh doanh "
     "(văn bản hợp nhất)", "2026-03-05", None, (), 9),
    ("text_sources/27-2026-VBHN-ND-BTC_DUNG-LAI.txt", "27/2026/VBHN-NĐ-BTC",
     "Nghị định quy định xử phạt vi phạm hành chính về thuế, hóa đơn (văn bản hợp nhất)", "2020-12-05", None, (), 48),
]

MAX_CHARS = 6000     # an Article longer than this is split by Khoản
HARD_MAX = 7000      # any chunk longer than this is cut on line breaks (~1750 tokens; the model was tuned on 2048)
ARTICLE_RE = re.compile(r"^\s*Điều (\d+)([a-zđ]?)\.", re.M)
CLAUSE_RE = re.compile(r"^(\d{1,2})\. ", re.M)
# First signature-block line after the last Article ends the body; the varieties seen across the corpus.
SIG_RE = re.compile(r"^\s*(TM\.|KT\.|Q\.|XÁC THỰC VĂN BẢN HỢP NHẤT|CHỦ TỊCH QUỐC HỘI|BỘ TRƯỞNG|THỐNG ĐỐC|Nơi nhận:)",
                    re.M)
APPENDIX_RE = re.compile(r"^\s*(?:Phụ lục|PHỤ LỤC)(?:\s+(?:số\s+)?([IVX]+|\d+))?\s*$", re.M)


def extract(pdf: Path, layout: bool = False) -> str:
    """Raw mode reads paragraphs best; `-layout` keeps table columns (used for appendices).
    A .txt source (rebuilt or typed text) is read as it is."""
    if pdf.suffix == ".txt":
        text = pdf.read_text(encoding="utf-8")
    else:
        cmd = ["pdftotext"] + (["-layout"] if layout else []) + [str(pdf), "-"]
        text = subprocess.run(cmd, check=True, capture_output=True, text=True).stdout
    lines = []
    for line in text.replace("\f", "\n").splitlines():
        line = re.sub(r" {3,}", "   ", line.rstrip())   # layout padding: keep column breaks, drop the bulk
        # page header (layout mode puts the page number first on even pages) / bare page number
        if re.match(r"\s*(\d{1,3}\s+)?CÔNG BÁO/", line) or re.fullmatch(r"\s*\d{1,3}", line):
            continue
        lines.append(line)
    return re.sub(r"\n{2,}", "\n", "\n".join(lines))


def body_end(text: str) -> int:
    """Offset of the signature block that follows the last Article heading."""
    last = list(ARTICLE_RE.finditer(text))[-1]
    sig = SIG_RE.search(text, last.end())
    assert sig, "no signature block after the last Article"
    return sig.start()


def split_articles(text: str) -> tuple[list[tuple[str, str]], list[str]]:
    """Return ([(article_no, article_text)], dropped_article_nos) from Điều 1 up to the signature block.

    Keeps headings that continue the 1, 2, 3… sequence (lettered inserts like 70a allowed, small gaps allowed).
    A heading that breaks it is an Article of an amending document that a consolidated text (VBHN) appends or
    inserts, e.g. "Điều 152" inside the Accounting Law: its block is dropped, it would give a wrong citation.
    """
    body = text[ARTICLE_RE.search(text).start(): body_end(text)]
    # Drop chapter/section headings: a "Chương I" / "Mục 1" line and the ALL-CAPS title lines right after it.
    # Only when nothing or an ALL-CAPS title follows the number: "Chương II và Chương III Nghị định này." is prose
    # wrapped onto a new line.
    kept, in_title = [], False
    for line in body.splitlines():
        heading = re.match(r"\s*(Chương|Mục) [IVXLC\d]+\b[.:]?\s*(.*)$", line)
        if heading and (not heading.group(2) or heading.group(2).isupper()):
            in_title = True
            continue
        if in_title and line.isupper():
            continue
        in_title = False
        kept.append(line)
    parts = ARTICLE_RE.split("\n".join(kept))   # ["", num, suffix, text, num, suffix, text, ...]
    arts, dropped, last = [], [], 0
    for i in range(1, len(parts), 3):
        num, suffix, rest = int(parts[i]), parts[i + 1], parts[i + 2]
        if (last < num <= last + 3 and not suffix) or (num == last and suffix):
            arts.append((f"{num}{suffix}", f"Điều {num}{suffix}.{rest}".strip()))
            last = num
        else:
            dropped.append(f"{num}{suffix}")
    return arts, dropped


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
    return clauses


def windows(text: str, context_lines: int = 1) -> list[str]:
    """Cut text longer than HARD_MAX on line breaks; every part after the first repeats the first lines."""
    if len(text) <= HARD_MAX:
        return [text]
    lines = text.splitlines()
    context = "\n".join(lines[:context_lines])
    parts, cur = [], []
    for line in lines:
        if cur and len("\n".join(cur)) + len(line) > HARD_MAX - len(context):
            parts.append("\n".join(cur))
            cur = [context]
        cur.append(line)
    parts.append("\n".join(cur))
    return parts


def appendices(layout_text: str, keep: tuple[str, ...]) -> list[tuple[str, str]]:
    """[(label, text)] for the kept Phụ lục sections after the signature block, from layout-mode text."""
    if not keep:
        return []
    tail = layout_text[body_end(layout_text):]
    parts = APPENDIX_RE.split(tail)   # [before, label, text, label, text, ...]; label None = unnumbered
    found = {(parts[i] or ""): parts[i + 1] for i in range(1, len(parts), 2)}
    missing = set(keep) - set(found)
    assert not missing, f"appendix not found: {missing}"
    return [(f"Phụ lục {k}".strip(), f"Phụ lục {k}".strip() + "\n" + found[k].strip("\n")) for k in keep]


def main() -> None:
    OUT.parent.mkdir(exist_ok=True)
    rows = []
    print("%-24s %-10s %-10s %4s %5s %6s  %s" % ("document", "from", "to", "art", "chunk", "max", "dropped"))
    for rel, number, title, eff_from, eff_to, keep, expected in DOCS:
        pdf = CORPUS / rel
        arts, dropped = split_articles(extract(pdf))
        assert len(arts) == expected, f"{number}: {len(arts)} articles, expected {expected}; re-check the split"
        pieces = [(f"Điều {no}", clause, part)
                  for no, text in arts for clause, chunk in split_clauses(text) for part in windows(chunk)]
        pieces += [(label, None, part) for label, text in appendices(extract(pdf, layout=True), keep)
                   for part in windows(text, context_lines=2)]
        prefix = Path(rel).name.split("_")[0]
        for ordinal, (article, clause, text) in enumerate(pieces, 1):
            rows.append({"chunk_id": f"{prefix}-{ordinal:04d}", "doc_number": number, "doc_title": title,
                         "article": article, "clause": clause, "ordinal": ordinal,
                         "effective_from": eff_from, "effective_to": eff_to, "text": text})
        print("%-24s %-10s %-10s %4d %5d %6d  %s" % (number, eff_from, eff_to or "-", len(arts), len(pieces),
                                                    max(len(t) for _, _, t in pieces), " ".join(dropped) or "-"))
    with OUT.open("w") as f:
        for r in rows:
            f.write(json.dumps(r, ensure_ascii=False) + "\n")
    # self-check
    assert len({r["chunk_id"] for r in rows}) == len(rows)
    assert all(r["text"] and "CÔNG BÁO" not in r["text"] and len(r["text"]) <= HARD_MAX for r in rows)
    print(f"wrote {len(rows)} chunks from {len(DOCS)} documents -> {OUT}")


if __name__ == "__main__":
    main()
