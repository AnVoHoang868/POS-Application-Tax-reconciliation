"""Amendments applied to the tax corpus at ingest, so retrieval and answers see the law as amended (M13 R1).

Vietnamese decrees are often amended by a later decree instead of being reissued, and the official consolidated
text (văn bản hợp nhất) comes out months later. Until it is ingested, each amendment is listed here and applied to
the target's chunks, like a consolidated text would: the chunk gets the amended wording, and `amended_by` names the
amending provision so the answer and its citation can say so. The amending document stays in the corpus unchanged.

An amendment that cannot be applied raises: silently ingesting the old wording is the bug this module exists for
(the agent quoted the 500 triệu threshold that NĐ 141/2026 raised to 01 tỷ, found 2026-11-09).

shortcut: amendments apply on every date. Correct while the amending document takes effect no later than its target
(NĐ 141 from 2026-01-01, NĐ 68 from 2026-03-05); split the text by date if a later amendment changes the law mid-way.
"""
from __future__ import annotations

import re
from collections import defaultdict
from dataclasses import dataclass
from typing import Optional

Place = tuple[str, Optional[str]]  # ("Điều 11", "Khoản 3"); clause None = the whole Article


class AmendmentError(ValueError):
    """An amendment could not be applied to the chunks being ingested."""


@dataclass(frozen=True)
class Amendment:
    target: str                  # amended document number
    places: tuple[Place, ...]    # where it applies, as the amending text names them
    source: str                  # amending document number
    source_place: Place          # the amending provision
    old: Optional[str] = None    # phrase amendment: `old` becomes `new` in each place
    new: Optional[str] = None    # old=None: each place is replaced by the text quoted in the source provision


AMENDMENTS: tuple[Amendment, ...] = (
    # NĐ 141/2026 Điều 1 khoản 1: the household revenue threshold rises from 500 triệu to 01 tỷ đồng
    Amendment("68/2026/NĐ-CP",
              (("Điều 3", None), ("Điều 4", None), ("Điều 8", "Khoản 1"), ("Điều 9", None), ("Điều 10", None),
               ("Điều 11", "Khoản 3"), ("Điều 12", "Khoản 1"), ("Điều 12", "Khoản 2"), ("Điều 17", "Khoản 4"),
               ("Điều 18", "Khoản 3")),
              "141/2026/NĐ-CP", ("Điều 1", "Khoản 1"), old="500 triệu đồng", new="01 tỷ đồng"),
    # NĐ 141/2026 Điều 1 khoản 2: khoản 5 Điều 8 (e-invoices) is rewritten
    Amendment("68/2026/NĐ-CP", (("Điều 8", "Khoản 5"),), "141/2026/NĐ-CP", ("Điều 1", "Khoản 2")),
)


def label(document: str, place: Place) -> str:
    """Same form as `Chunk.source`: "Khoản 1, Điều 1, 141/2026/NĐ-CP"."""
    return ", ".join(p for p in (place[1], place[0], document) if p)


def _clause_span(text: str, clause: str) -> tuple[int, int]:
    """[start, end) of "N. ..." up to "N+1. " (or the end); a clause chunk also starts with its Article heading."""
    n = int(clause.split()[-1])
    start = re.search(rf"(?m)^[ \t]*{n}\.\s", text)
    if start is None:
        raise AmendmentError(f"{clause} not found")
    following = re.compile(rf"(?m)^[ \t]*{n + 1}\.\s").search(text, start.end())
    return start.start(), following.start() if following else len(text)


def _locate(chunks: list[dict], document: str, place: Place) -> tuple[dict, int, int]:
    article, clause = place
    for chunk in chunks:
        if chunk["article"] == article and chunk["clause"] in (clause, None):
            if clause is None:
                return chunk, 0, len(chunk["text"])
            try:
                return (chunk, *_clause_span(chunk["text"], clause))
            except AmendmentError:
                continue  # Article split by clause: this chunk holds another one
    raise AmendmentError(f"{label(document, place)} is not in the chunks being ingested")


def apply_amendments(rows: list[dict], amendments: tuple[Amendment, ...] = AMENDMENTS) -> list[dict]:
    """Copy of the ingest rows with every applicable amendment applied; raises AmendmentError if one cannot be."""
    rows = [dict(row) for row in rows]
    by_document: dict[str, list[dict]] = defaultdict(list)
    for row in rows:
        by_document[row["doc_number"]].append(row)

    for a in amendments:
        if a.target not in by_document:
            continue
        if a.source not in by_document:
            raise AmendmentError(f"{a.target} is amended by {a.source}: ingest both together")
        if a.old is None:
            source, start, end = _locate(by_document[a.source], a.source, a.source_place)
            quoted = re.search(r"“(.*)[”\"]", source["text"][start:end], re.S)  # PDFs close the quote with " or ”
            if quoted is None:
                raise AmendmentError(f"no quoted text in {label(a.source, a.source_place)}")
            replacement = quoted.group(1).strip()
        tag = label(a.source, a.source_place)

        for place in a.places:
            row, start, end = _locate(by_document[a.target], a.target, place)
            text = row["text"]
            if a.old is not None:
                # The phrase may be split by a PDF line break, so words match across any whitespace
                part, count = re.subn(r"\s+".join(map(re.escape, a.old.split())), a.new, text[start:end])
                if not count:
                    raise AmendmentError(f'"{a.old}" not found in {label(a.target, place)}')
            else:
                part = replacement + ("\n" if end < len(text) else "")
            row["text"] = text[:start] + part + text[end:]
            tags = row["amended_by"].split("; ") if row.get("amended_by") else []
            row["amended_by"] = "; ".join(tags if tag in tags else [*tags, tag])  # two clauses of one chunk: one tag
    return rows
