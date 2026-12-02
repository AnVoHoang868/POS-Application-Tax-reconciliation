"""Rebuild consolidated texts (văn bản hợp nhất) that are published only as scans, from official text-layer sources.

24/2026/VBHN-TT-BTC and 27/2026/VBHN-NĐ-BTC exist only as signed scans. Their content is, by definition, a base
document plus later amendments, and every one of those has a text-layer PDF in the Official Gazette (Công báo).
This script takes the base text, applies the amendments listed below (each names the amending provision; the new
wording is taken from the quoted block of that provision, never typed), and writes a plain-text file that
`parse_chunk.py` reads like any other document. Every operation must match exactly where it says, or the run stops.

`--verify` diffs each rebuilt Article against OCR of the official scan (`ocr_pages.py`) and prints long
disagreements; OCR is only the referee here, the corpus text never comes from it.

Usage:  .venv/bin/python research/week4/consolidate.py [--verify ocr_24.txt ocr_27.txt]
"""
from __future__ import annotations

import difflib
import re
import sys
from collections import OrderedDict
from dataclasses import dataclass, field
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from parse_chunk import CORPUS, extract, split_articles  # noqa: E402

SOURCES = CORPUS / "text_sources"
POINTS = "a b c d đ e g h i k l m n o p q r s t u v x y".split()
CLAUSE_LINE = re.compile(r"^(\d{1,2})\.\s")
POINT_LINE = re.compile(r"^([a-zđ])\)\s?")
REPEALED = "(được bãi bỏ)"


# ==========================================
# TEXT CLEAN-UP
# ==========================================
FOOTNOTE_START = re.compile(
    r"^(Điều|Khoản|Điểm|Cụm từ|Tên Điều|Tên Chương|Mục|Chương|Phụ lục|Mẫu|Các mẫu|Đoạn)\b[^\n]{0,160}?"
    r"(được (sửa đổi|bổ sung|bãi bỏ|thay thế|thay)|được sửa đổi, bổ sung)")
LOWER = "a-zàáạảãâầấậẩẫăằắặẳẵèéẹẻẽêềếệểễìíịỉĩòóọỏõôồốộổỗơờớợởỡùúụủũưừứựửữỳýỵỷỹđ"
MARKER = re.compile(rf"(?<=[{LOWER}\)”])\d{{1,2}}(?=[\s,.;:)]|$)", re.M)


def strip_footnotes(text: str) -> str:
    """Drop the footnotes of a consolidated text and the reference numbers glued to the words they annotate.

    In pdftotext output a footnote is its number on a line of its own (already dropped by `extract` as a page
    number), then "Điểm này được bổ sung theo quy định tại …, có hiệu lực kể từ ngày … năm 2022." over 1-3 lines.
    """
    out, skipped, count = [], [], 0
    for line in text.splitlines():
        if not skipped and FOOTNOTE_START.match(line.strip()):
            skipped = [line]
        elif skipped:
            skipped.append(line)
        else:
            out.append(line)
            continue
        if re.search(r"năm \d{4}\.?\s*$", line):
            skipped, count = [], count + 1
        elif len(skipped) > 4:
            raise ValueError("footnote without its closing date: " + " / ".join(skipped))
    strip_footnotes.count = count
    return MARKER.sub("", "\n".join(out))


QUOTED_NOTE = re.compile(
    r"^(Nghị định số \d+/\d{4}/NĐ-CP có căn cứ ban hành như sau:"
    r"|Điều [^\n]{0,40}Nghị định số \d+/\d{4}/NĐ-CP, có hiệu lực kể từ ngày)")
GAZETTE_NOISE = re.compile(r"^\s*(\((Xem tiếp|Tiếp theo) Công báo số[^)]*\)|Người ký:|Email:|Cơ quan:|Thời gian ký:)")


def strip_quoted_notes(text: str) -> str:
    """Drop notes that quote an amending document's own articles (its legal bases; its transitional, duty and
    effect articles) and the gazette's issue-continuation and e-signature lines. Left in, the quoted "Điều 8.",
    "Điều 9." of NĐ 102 would be cut as Articles and take the rest of Điều 44 with them."""
    out, skipping = [], False
    for line in text.splitlines():
        if GAZETTE_NOISE.match(line):
            continue
        if not skipping and QUOTED_NOTE.match(line.strip()):
            skipping = True
        if skipping:
            if re.search(r"\.”\s*$", line):   # the quoted block ends with '.”'
                skipping = False
            continue
        out.append(line)
    assert not skipping, "a quoted note never closed"
    return "\n".join(out)


def norm(s: str) -> str:
    return re.sub(r"\s+", " ", s).strip()


# ==========================================
# DOCUMENT TREE: Article > Clause (khoản) > Point (điểm)
# ==========================================
@dataclass
class Clause:
    head: list[str]
    points: "OrderedDict[str, list[str]]" = field(default_factory=OrderedDict)

    def lines(self) -> list[str]:
        return self.head + [line for p in self.points.values() for line in p]


@dataclass
class Article:
    head: list[str]                                    # heading + any lines before the first clause or point
    clauses: "OrderedDict[str, Clause]" = field(default_factory=OrderedDict)
    points: "OrderedDict[str, list[str]]" = field(default_factory=OrderedDict)  # points directly under the Article

    def lines(self) -> list[str]:
        return (self.head + [line for c in self.clauses.values() for line in c.lines()]
                + [line for p in self.points.values() for line in p])


def parse_points(lines: list[str], any_start: bool = False) -> tuple[list[str], "OrderedDict[str, list[str]]"]:
    """Split lines into (intro, points a), b), …); a line counts only if it carries the next expected letter.
    `any_start`: a quoted amending block may begin at any letter ("đ) … e) … g) …")."""
    head, points, expect = [], OrderedDict(), 0
    for line in lines:
        m = POINT_LINE.match(line)
        if m and any_start and m.group(1) in POINTS and POINTS.index(m.group(1)) >= expect:
            expect = POINTS.index(m.group(1))  # an amending block lists only the points it changes (d, e: not đ)
        if m and expect < len(POINTS) and m.group(1) == POINTS[expect]:
            points[m.group(1)] = [line]
            expect += 1
        elif points:
            points[next(reversed(points))].append(line)
        else:
            head.append(line)
    return head, points


def parse_article(text: str) -> Article:
    lines = text.splitlines()
    clauses, expect, head, current = OrderedDict(), 1, [], None
    for line in lines:
        # a footnote number glued to the clause number: "28. Phạt tiền" is khoản 2 with footnote 8
        # ("3.10 Phạt tiền": the footnote number after the dot)
        glued = re.match(rf"^{expect}(\d{{1,2}})\.\s", line) or re.match(rf"^{expect}\.(\d{{1,2}})\s", line)
        if glued and not line.startswith(f"{expect}. "):
            line = f"{expect}. " + line[glued.end():].lstrip()
        m = CLAUSE_LINE.match(line)
        if m and int(m.group(1)) == expect:
            current = clauses[m.group(1)] = []
            expect += 1
        (current if current is not None else head).append(line)
    if clauses:
        return Article(head, OrderedDict((k, Clause(*parse_points(v))) for k, v in clauses.items()))
    intro, points = parse_points(lines)
    return Article(intro, points=points)


class Document:
    def __init__(self, text: str):
        arts, dropped = split_articles(text)
        self.dropped = dropped
        self.articles: OrderedDict[str, Article] = OrderedDict((no, parse_article(t)) for no, t in arts)

    def article(self, no: str) -> Article:
        if no not in self.articles:
            raise KeyError(f"Điều {no} not in the base text")
        return self.articles[no]

    def text(self) -> str:
        return "\n".join(line for a in self.articles.values() for line in a.lines())


# ==========================================
# OPERATIONS
# ==========================================
@dataclass(frozen=True)
class Op:
    """One amendment. `where` = (Article, clause or None, point or None); `anchor` = lines of the amending
    document, searched in order, after which the first quoted block holds the new wording."""
    kind: str                       # replace | insert | repeal | rename | phrase
    where: tuple
    source: str                     # amending provision, for the report
    doc: str = ""                   # amending document key in SOURCE_TEXTS
    anchor: tuple[str, ...] = ()
    labels: tuple[str, ...] = ()    # replace/insert: units of the quoted block to use, in order
    old: str = ""                   # phrase
    new: str = ""


def quoted_block(text: str, anchor: tuple[str, ...]) -> list[str]:
    """Lines of the first “…” block after the anchor lines (matched across PDF line breaks)."""
    flat, pos = norm(text), 0
    for a in anchor:
        i = flat.find(norm(a), pos)
        if i < 0:
            raise ValueError(f"anchor not found: {a!r}")
        pos = i + len(norm(a))
    start = flat.index("“", pos) + 1
    # The block ends at the first closing quote followed by end-of-instruction punctuation and a new instruction
    # (or the end): an inner “…” inside the block is followed by more prose instead.
    end = re.compile(r"[”\"]\s*[.;,]?\s*(?=$|\d{1,2}\. |[a-zđ]\) |Điều \d)").search(flat, start)
    if end is None:
        raise ValueError(f"no closing quote after {anchor[-1]!r}")
    return reflow(flat[start:end.start()])


def reflow(flat: str) -> list[str]:
    """Put clause / point / Article labels back at line starts so the block parses like the base text."""
    # not after "Điều" / "khoản" / "điểm": "Điều 1. Phạm vi" is a heading, "khoản 1. Trường hợp" is prose
    flat = re.sub(r"(?<!Điều)(?<!khoản)(?<!Khoản)(?<!điểm) (?=(?:\d{1,2}\.|[a-zđ]\)) [A-ZĐÀ-Ỹ])", "\n", flat)
    flat = re.sub(r" (?=Điều \d+[a-z]?\. )", "\n", flat)
    return flat.split("\n")


def units(block: list[str], level: str) -> "OrderedDict[str, list[str]]":
    """Units of a quoted block; numbering may start anywhere (an inserted "10. …") and must increase."""
    if level == "point":
        return parse_points(block, any_start=True)[1]
    found: OrderedDict[str, list[str]] = OrderedDict()
    for line in block:
        m = CLAUSE_LINE.match(line)
        if m and (not found or int(m.group(1)) > int(next(reversed(found)))):
            found[m.group(1)] = [line]
        elif found:
            found[next(reversed(found))].append(line)
    return found


def apply(doc: Document, op: Op, texts: dict[str, str]) -> None:
    art_no, clause, point = (list(op.where) + [None, None])[:3]
    art = doc.article(art_no)
    block = quoted_block(texts[op.doc], op.anchor) if op.kind in ("replace", "insert", "rename") else []

    if op.kind == "rename":
        first = next((i for i, l in enumerate(art.head) if CLAUSE_LINE.match(l) or POINT_LINE.match(l)), len(art.head))
        assert block[0].startswith(f"Điều {art_no}."), (op.source, block[0][:40])
        art.head[:first] = [" ".join(block)]
        return

    if op.kind == "replace" and clause is None and point is None:        # whole Article
        assert block[0].startswith(f"Điều {art_no}."), (op.source, block[0][:40])
        doc.articles[art_no] = parse_article("\n".join(block))
        return

    if op.kind in ("replace", "insert"):
        level = "point" if (point is not None or op.kind == "insert" and op.labels[0] in POINTS) else "clause"
        new = units(block, level)
        missing = [l for l in op.labels if l not in new]
        assert not missing, f"{op.source}: quoted block lacks {missing} (has {list(new)})"
        if level == "clause":
            container = art.clauses
            make = lambda lines: Clause(*parse_points(lines))
        else:
            container = art.clauses[clause].points if clause else art.points
            make = lambda lines: lines
        if op.kind == "replace":
            for label in op.labels:
                assert label in container, f"{op.source}: {label} not in Điều {art_no} {clause or ''}"
                container[label] = make(new[label])
        else:
            after = op.where[-1]  # insert right after this sibling
            items = list(container.items())
            idx = [k for k, _ in items].index(after) + 1
            assert all(l not in container for l in op.labels), f"{op.source}: {op.labels} already present"
            items[idx:idx] = [(l, make(new[l])) for l in op.labels]
            container.clear()
            container.update(items)
        return

    if op.kind == "repeal":
        if clause is None:
            doc.articles[art_no] = Article([f"{art.head[0].split('.')[0]}. {REPEALED}"])
        elif point is None:
            art.clauses[clause] = Clause([f"{clause}. {REPEALED}"])
        else:
            pts = art.clauses[clause].points if clause != "-" else art.points
            assert point in pts, f"{op.source}: điểm {point} not in Điều {art_no} khoản {clause}"
            pts[point] = [f"{point}) {REPEALED}"]
        return

    if op.kind == "phrase":
        if clause is None:
            scope = art.head if point is None else art.points[point]
        elif point is None:
            scope = art.clauses[clause].head
        else:
            scope = art.clauses[clause].points[point]
        joined = "\n".join(scope)
        pattern = r"\s+".join(map(re.escape, op.old.split()))
        new_text, n = re.subn(pattern, op.new, joined)
        assert n, f'{op.source}: "{op.old}" not found in {op.where}'
        scope[:] = new_text.split("\n")
        return
    raise ValueError(op.kind)


# ==========================================
# 24/2026/VBHN-TT-BTC = TT 18/2026 + TT 50/2026 + TT 89/2026 (Điều 99 khoản 4 điểm đ)
# ==========================================
OPS_24 = (
    Op("replace", ("1",), "Điều 1 TT 50/2026/TT-BTC", "tt50", ("Điều 1. Sửa đổi, bổ sung Điều 1",)),
    Op("repeal", ("4", "2", "a"), "điểm đ khoản 4 Điều 99 TT 89/2026/TT-BTC"),
    Op("repeal", ("4", "2", "c"), "điểm đ khoản 4 Điều 99 TT 89/2026/TT-BTC"),
    Op("repeal", ("4", "3"), "điểm đ khoản 4 Điều 99 TT 89/2026/TT-BTC"),
    Op("replace", ("5", "2"), "Điều 2 TT 50/2026/TT-BTC", "tt50", ("Điều 2. Sửa đổi, bổ sung khoản 2 Điều 5",), ("2",)),
)

# ==========================================
# 27/2026/VBHN-NĐ-BTC = 03/VBHN-BTC (NĐ 125/2020 + NĐ 102/2021) + NĐ 310/2025 + NĐ 291/2026
# ==========================================
I = "Điều 1 NĐ 310/2025/NĐ-CP"


def k(n: str, *sub: str) -> str:
    return f"khoản {n}{' điểm ' + sub[0] if sub else ''} {I}"


OPS_27 = (
    Op("replace", ("2", "1"), k("1", "a"), "nd310", ("1. Sửa đổi, bổ sung khoản 1; bổ sung khoản 10 vào Điều 2", "a) Sửa đổi, bổ sung khoản 1 như sau:"), ("1",)),
    Op("insert", ("2", "9"), k("1", "b"), "nd310", ("b) Bổ sung khoản 10 vào sau khoản 9 như sau:",), ("10",)),
    Op("replace", ("3", "1", "a"), k("2"), "nd310", ("2. Sửa đổi, bổ sung điểm a khoản 1 Điều 3 như sau:",), ("a",)),
    Op("replace", ("5", "3", "a"), k("3", "a"), "nd310", ("3. Sửa đổi điểm a, b, c khoản 3", "a) Sửa đổi điểm a, b, c khoản 3 như sau:"), ("a", "b", "c")),
    Op("insert", ("5", "3", "d"), k("3", "b"), "nd310", ("b) Bổ sung điểm đ, e, g vào sau điểm d khoản 3 như sau:",), ("đ", "e", "g")),
    Op("replace", ("6", "2"), k("4"), "nd310", ("4. Sửa đổi, bổ sung khoản 2 Điều 6 như sau:",), ("2",)),
    Op("replace", ("7", "1", "b"), k("5", "a"), "nd310", ("5. Sửa đổi, bổ sung điểm b khoản 1", "a) Sửa đổi, bổ sung điểm b khoản 1 như sau:"), ("b",)),
    Op("replace", ("7", "3", "d"), k("5", "b"), "nd310", ("5. Sửa đổi, bổ sung điểm b khoản 1", "b) Sửa đổi, bổ sung điểm d, e khoản 3 như sau:"), ("d", "e")),
    Op("replace", ("7", "4", "d"), k("5", "c"), "nd310", ("5. Sửa đổi, bổ sung điểm b khoản 1", "c) Sửa đổi, bổ sung điểm d khoản 4 như sau:"), ("d",)),
    Op("replace", ("8", "1", "c"), k("6", "a"), "nd310", ("6. Sửa đổi, bổ sung điểm c, d khoản 1", "a) Sửa đổi, bổ sung điểm c, d khoản 1 như sau:"), ("c", "d")),
    Op("replace", ("8", "2", "a"), k("6", "b"), "nd310", ("6. Sửa đổi, bổ sung điểm c, d khoản 1", "b) Sửa đổi, bổ sung điểm a, b khoản 2 như sau:"), ("a", "b")),
    Op("replace", ("9", "3"), k("7"), "nd310", ("7. Sửa đổi, bổ sung khoản 3 Điều 9 như sau:",), ("3",)),
    Op("rename", ("10",), k("8", "a"), "nd310", ("8. Sửa đổi tên Điều 10", "a) Sửa đổi tên Điều 10 như sau:")),
    Op("replace", ("10", "1"), k("8", "b"), "nd310", ("8. Sửa đổi tên Điều 10", "b) Sửa đổi, bổ sung khoản 1 như sau:"), ("1",)),
    Op("insert", ("10", "2", "c"), k("8", "c"), "nd310", ("8. Sửa đổi tên Điều 10", "c) Bổ sung điểm d vào sau điểm c khoản 2 như sau:"), ("d",)),
    Op("insert", ("10", "4"), k("8", "d"), "nd310", ("8. Sửa đổi tên Điều 10", "d) Bổ sung khoản 5 vào sau khoản 4 như sau:"), ("5",)),
    Op("replace", ("11", "6"), k("9"), "nd310", ("9. Sửa đổi, bổ sung khoản 6 Điều 11 như sau:",), ("6",)),
    Op("replace", ("13", "5"), k("10", "a"), "nd310", ("10. Sửa đổi, bổ sung khoản 5; sửa đổi điểm a khoản 6 Điều 13", "a) Sửa đổi, bổ sung khoản 5 như sau:"), ("5",)),
    Op("replace", ("13", "6", "a"), k("10", "b"), "nd310", ("10. Sửa đổi, bổ sung khoản 5; sửa đổi điểm a khoản 6 Điều 13", "b) Sửa đổi điểm a khoản 6 như sau:"), ("a",)),
    Op("replace", ("16", "1", "c"), k("11"), "nd310", ("11. Sửa đổi điểm c khoản 1 Điều 16 như sau:",), ("c",)),
    Op("replace", ("19",), k("12"), "nd310", ("12. Sửa đổi, bổ sung Điều 19 như sau:",)),
    Op("replace", ("22", "2"), k("13"), "nd310", ("13. Sửa đổi khoản 2 Điều 22 như sau:",), ("2",)),
    Op("replace", ("24", "2"), k("14", "a"), "nd310", ("14. Sửa đổi, bổ sung khoản 2, khoản 3 và khoản 6 Điều 24", "a) Sửa đổi, bổ sung khoản 2 như sau:"), ("2",)),
    Op("replace", ("24", "3"), k("14", "b"), "nd310", ("14. Sửa đổi, bổ sung khoản 2, khoản 3 và khoản 6 Điều 24", "b) Sửa đổi, bổ sung khoản 3 như sau:"), ("3",)),
    Op("replace", ("24", "6"), k("14", "c"), "nd310", ("14. Sửa đổi, bổ sung khoản 2, khoản 3 và khoản 6 Điều 24", "c) Sửa đổi, bổ sung khoản 6 như sau:"), ("6",)),
    Op("rename", ("25",), k("15"), "nd310", ("15. Sửa đổi tên Điều 25 như sau:",)),
    Op("replace", ("26", "3", "a"), k("16"), "nd310", ("16. Sửa đổi điểm a khoản 3 Điều 26 như sau:",), ("a",)),
    Op("replace", ("27",), k("17"), "nd310", ("17. Sửa đổi Điều 27 như sau:",)),
    Op("replace", ("31",), k("18"), "nd310", ("18. Sửa đổi, bổ sung Điều 31 như sau:",)),
    Op("replace", ("32", "1"), k("19", "a"), "nd310", ("19. Sửa đổi, bổ sung khoản 1, khoản 3, khoản 4 và khoản 5 Điều 32", "a) Sửa đổi, bổ sung khoản 1 như sau:"), ("1",)),
    Op("replace", ("32", "3"), k("19", "b"), "nd310", ("19. Sửa đổi, bổ sung khoản 1, khoản 3, khoản 4 và khoản 5 Điều 32", "b) Sửa đổi, bổ sung khoản 3 như sau:"), ("3",)),
    Op("replace", ("32", "4"), k("19", "c"), "nd310", ("19. Sửa đổi, bổ sung khoản 1, khoản 3, khoản 4 và khoản 5 Điều 32", "c) Sửa đổi, bổ sung khoản 4 như sau:"), ("4",)),
    Op("replace", ("32", "5"), k("19", "d"), "nd310", ("19. Sửa đổi, bổ sung khoản 1, khoản 3, khoản 4 và khoản 5 Điều 32", "d) Sửa đổi, bổ sung khoản 5 như sau:"), ("5",)),
    Op("replace", ("33", "1"), k("20"), "nd310", ("20. Sửa đổi khoản 1 Điều 33 như sau:",), ("1",)),
    Op("replace", ("36", "2", "b"), k("21"), "nd310", ("21. Sửa đổi, bổ sung điểm b khoản 2 Điều 36 như sau:",), ("b",)),
    Op("replace", ("37", "1"), k("22"), "nd310", ("22. Sửa đổi, bổ sung khoản 1 Điều 37 như sau:",), ("1",)),
    Op("replace", ("41", "2", "a"), k("23"), "nd310", ("23. Sửa đổi, bổ sung điểm a khoản 2 Điều 41 như sau:",), ("a",)),
    # Điều 2 khoản 1 NĐ 310: "thanh tra thuế" -> "thanh tra" in six places
    *(Op("phrase", w, "khoản 1 Điều 2 NĐ 310/2025/NĐ-CP", old="thanh tra thuế", new="thanh tra") for w in (
        ("15",), ("15", "1", "d"), ("15", "1", "đ"), ("15", "2", "a"), ("29", "2", "b"), ("36", "2", "a"))),
    # Điều 2 khoản 2 NĐ 310: repeals
    *(Op("repeal", w, "khoản 2 Điều 2 NĐ 310/2025/NĐ-CP") for w in (
        ("7", "2"), ("16", "1", "b"), ("20",), ("21",), ("22", "1"), ("22", "3", "a"), ("23",),
        ("24", "1", "a"), ("24", "4", "a"), ("24", "5"), ("28", "2"), ("32", "2"), ("33", "2", "d"), ("34",),
        ("35", "2"))),
    # NĐ 291/2026: Điều 1 rewrites điểm d khoản 3 Điều 5; Điều 2 adds Điều 19a (inserted after Điều 19 below)
    Op("replace", ("5", "3", "d"), "Điều 1 NĐ 291/2026/NĐ-CP", "nd291", ("Điều 1. Sửa đổi, bổ sung điểm d khoản 3 Điều 5",), ("d",)),
)
# Applied after OPS_27: Điều 3 NĐ 291/2026 adds "Điều 19a" after "19" in 11 places; the resulting wording is
# read from the official scan (khoản 6 Điều 2 has no comma there, the other ten do)
_P291 = "Điều 3 NĐ 291/2026/NĐ-CP"
PHRASES_27: tuple[Op, ...] = (
    Op("phrase", ("2", "6"), _P291, old="14 và 19 Nghị định", new="14 và 19 Điều 19a Nghị định"),
    Op("phrase", ("7", "4", "a"), _P291, old="Điều 19 và Chương III", new="Điều 19, Điều 19a và Chương III"),
    Op("phrase", ("7", "4", "d"), _P291, old="tại Điều 19 Nghị định", new="tại Điều 19, Điều 19a Nghị định"),
    *(Op("phrase", w, _P291, old="và 19 Chương II", new="và 19, Điều 19a Chương II")
      for w in (("32", "3", "b"), ("32", "4", "b"), ("32", "5", "b"), ("33", "1", "b"))),
    *(Op("phrase", w, _P291, old="15, 19 Chương II", new="15, 19, Điều 19a Chương II")
      for w in (("33", "1", "d"), ("33", "2", "c"), ("33", "2", "đ"))),
    Op("phrase", ("35", "1"), _P291, old="tại Điều 19 Nghị định", new="tại Điều 19, Điều 19a Nghị định"),
)


def insert_article_19a(doc: Document, texts: dict[str, str]) -> None:
    """Điều 2 NĐ 291/2026: Mục 3 and Điều 19a after Mục 2 Chương II (section headings are not kept)."""
    block = quoted_block(texts["nd291"], ("Điều 2. Bổ sung Mục 3 và Điều 19a vào sau Mục 2 Chương II",))
    start = next(i for i, l in enumerate(block) if l.startswith("Điều 19a."))
    items = list(doc.articles.items())
    idx = [k for k, _ in items].index("19") + 1
    items[idx:idx] = [("19a", parse_article("\n".join(block[start:])))]
    doc.articles = OrderedDict(items)


# ==========================================
# BUILD
# ==========================================
BUILDS = {
    "24": dict(number="24/2026/VBHN-TT-BTC", out="24-2026-VBHN-TT-BTC_DUNG-LAI.txt",
               title="Thông tư quy định về hồ sơ, thủ tục quản lý thuế đối với hộ kinh doanh, cá nhân kinh doanh",
               base=["18-2026-TT-BTC_Ho-so-thu-tuc-thue-HKD_CONGBAO.pdf"], footnotes=False,
               sources={"tt50": "50-2026-TT-BTC_Sua-TT18_CONGBAO.pdf"}, ops=OPS_24),
    "27": dict(number="27/2026/VBHN-NĐ-BTC", out="27-2026-VBHN-ND-BTC_DUNG-LAI.txt",
               title="Nghị định quy định xử phạt vi phạm hành chính về thuế, hóa đơn",
               base=["03-VBHN-BTC-2024_ND125-hop-nhat_phan1_CONGBAO.pdf",
                     "03-VBHN-BTC-2024_ND125-hop-nhat_phan2_CONGBAO.pdf"], footnotes=True,
               sources={"nd310": "310-2025-ND-CP_Sua-ND125_CONGBAO.pdf", "nd291": "291-2026-ND-CP_Sua-ND125_CONGBAO.pdf"},
               ops=OPS_27),
}


def base_text(spec: dict) -> str:
    parts = [extract(SOURCES / name) for name in spec["base"]]
    # A later gazette issue repeats the document's title block before "(Tiếp theo Công báo số …)"; drop it
    parts[1:] = [p[p.index("(Tiếp theo Công báo"):] for p in parts[1:]]
    text = "\n".join(parts)
    if spec["footnotes"]:
        text = strip_quoted_notes(strip_footnotes(text))
        # 03/VBHN-BTC prints the heading of Điều 29 without its dot ("Điều 29 Xử phạt …"); restore it
        text = re.sub(r"(?m)^Điều 29 Xử phạt", "Điều 29. Xử phạt", text)
        # The Phụ lục of forms (repealed by khoản 3 Điều 2 NĐ 310 except 01A/BB) is not part of the rebuild
        text = text[:text.index("\nPhụ lục\n")] if "\nPhụ lục\n" in text else text
    return text


def build(key: str) -> tuple[Document, str]:
    spec = BUILDS[key]
    doc = Document(base_text(spec))
    texts = {k: extract(SOURCES / v) for k, v in spec["sources"].items()}
    for op in spec["ops"]:
        try:
            apply(doc, op, texts)
        except Exception as e:  # say which amendment failed, then stop
            raise SystemExit(f"[{key}] {op.kind} {op.where} ({op.source}) failed: {e}") from e
    if key == "27":
        insert_article_19a(doc, texts)
        for op in PHRASES_27:
            apply(doc, op, texts)
    body = doc.text()
    header = (f"VĂN BẢN HỢP NHẤT {spec['number']}\n{spec['title']}\n"
              f"Dựng lại từ văn bản có lớp chữ trên Công báo: {', '.join(spec['base'])}; "
              f"sửa đổi: {', '.join(spec['sources'].values())} (consolidate.py)\n")
    return doc, header + body + "\nXÁC THỰC VĂN BẢN HỢP NHẤT\n"


# ==========================================
# VERIFY AGAINST OCR OF THE OFFICIAL SCAN
# ==========================================
OCR_NOISE = re.compile(r"(Người ký|NGƯỜI KÝ|Ký bởi|KÝ BỞI|Cơ quan:|Thời gian ký|Email:)")
# A footnote as OCR reads it: "15 Khoản này được bãi bỏ theo …" / "J1 Cụm tử … dược thay thế …" (tone marks vary)
OCR_FOOTNOTE = re.compile(r"^\s*\S{0,4}\s*(Khoản|Điểm|Diễm|Điều|Diều|Cụm|Mục|Tên|Chương|Đoạn|Các)\b[^\n(]{0,80}?"
                          r"[đd]ược (sửa|bổ|bồ|bố|bỗ|bãi|bài|bái|thay)", re.I)
OCR_FOOTNOTE_TAIL = re.compile(r"(hiệu l|k[ểếê] từ ngày)[^\n]{0,40}\d{4}\.?\s*\d{0,2}\s*$")
NOT_A_TITLE = {"Nghị", "Điều", "Chương", "Luật", "Thông", "Mục", "Quyết", "Khoản", "Phụ"}


def ocr_lines(path: Path) -> list[str]:
    """OCR lines without signature stamps and footnotes (a footnote runs to its "… năm 2026." line, at most 3)."""
    out, left = [], 0
    for line in path.read_text(encoding="utf-8").replace("\f", "\n").splitlines():
        if left:
            left = 0 if re.search(r"\d{4}\.?\s*\d{0,2}\s*$", line) else left - 1
            continue
        if OCR_FOOTNOTE.match(line):
            left = 0 if re.search(r"\d{4}\.?\s*\d{0,2}\s*$", line) else 3
            continue
        if not OCR_NOISE.search(line) and not OCR_FOOTNOTE_TAIL.search(line):
            out.append(line)
    return out


def ocr_articles(path: Path) -> dict[str, str]:
    """Article texts of the OCR, keyed by number. A heading is "Điều N" (a dot and a glued footnote number may
    follow) + a title word, and continues the numbering like `split_articles`: "Điều 29, khoản 1, 2 Điều 30 …"
    and "Điều 12 Nghị định …" at a line start are prose."""
    found: dict[str, list[str]] = {}
    current, last = None, 0
    for line in ocr_lines(path):
        # "Điều 10.7? Xử phạt", "Điều 20 43 (được bãi bỏ)": a footnote number may sit after the dot or a space
        m = re.match(r"^\s*Điều (\d+)([a-z]?)([.,]?\S{0,3}(?:\s+\d{1,2}\W?)?)\s+(\S+)", line)
        title = m.group(4) if m else ""
        if m and (title[0].isupper() or title[0] == "(") and ("." in m.group(3) or title not in NOT_A_TITLE):
            num, suffix = int(m.group(1)), m.group(2)
            if (last < num <= last + 3 and not suffix) or (num == last and suffix):
                current = found[f"{num}{suffix}"] = [line[m.start(4):]]
                last = num
                continue
        if current is not None:
            current.append(line)
    return {no: "\n".join(body) for no, body in found.items()}


def words(s: str) -> list[str]:
    return re.findall(r"\w+", s.lower())


def verify(doc: Document, ocr: Path, min_run: int = 8) -> None:
    theirs = ocr_articles(ocr)
    print(f"{'Điều':>5} {'similar':>7}  longest disagreements (rebuilt | OCR)")
    for no, art in doc.articles.items():
        mine = words("\n".join(art.lines())[len(f"Điều {no}."):])
        other = words(theirs.get(no, ""))
        sm = difflib.SequenceMatcher(None, mine, other, autojunk=False)
        bad = [(i1, i2, j1, j2) for op, i1, i2, j1, j2 in sm.get_opcodes()
               if op != "equal" and max(i2 - i1, j2 - j1) >= min_run]
        print(f"{no:>5} {sm.ratio():7.3f}  " + ("ok" if not bad else ""))
        for i1, i2, j1, j2 in bad[:4]:
            print(f"        - {' '.join(mine[i1:i2])[:110]!r}\n        + {' '.join(other[j1:j2])[:110]!r}")


def main(argv: list[str]) -> None:
    ocr = dict(zip(("24", "27"), map(Path, argv[argv.index("--verify") + 1:]))) if "--verify" in argv else {}
    for key, spec in BUILDS.items():
        doc, text = build(key)
        out = SOURCES / spec["out"]
        out.write_text(text, encoding="utf-8")
        print(f"{spec['number']}: {len(doc.articles)} articles, {len(spec['ops'])} amendments -> {out.name}"
              f"{' (dropped headings: ' + ' '.join(doc.dropped) + ')' if doc.dropped else ''}")
        if key in ocr:
            verify(doc, ocr[key])


if __name__ == "__main__":
    main(sys.argv[1:])
