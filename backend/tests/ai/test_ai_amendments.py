"""
Amendments applied at ingest (amendments.py): the corpus must carry the law as amended, or the agent quotes
superseded figures (it answered 500 triệu after NĐ 141/2026 raised the threshold to 01 tỷ). No DB, no network.
"""
import pytest

from app.modules.ai.amendments import AMENDMENTS, Amendment, AmendmentError, apply_amendments

TARGET, SOURCE = "68/TEST", "141/TEST"


def chunk(doc: str, article: str, clause, text: str) -> dict:
    return {"doc_number": doc, "doc_title": doc, "article": article, "clause": clause, "text": text,
            "ordinal": 1, "effective_from": "2026-01-01", "effective_to": None}


def corpus() -> list[dict]:
    return [
        # whole-Article chunk: only khoản 3 is amended, khoản 1 keeps its figure
        chunk(TARGET, "Điều 11", None, "Điều 11. Nộp thuế\n1. Mức 500 triệu đồng cũ.\n2. Khác.\n"
                                       "3. Doanh thu trên 500\ntriệu đồng thì kê khai."),
        # Article split by clause: each chunk repeats the Article heading
        chunk(TARGET, "Điều 8", "Khoản 1", "Điều 8. Nguyên tắc\n1. Từ 500 triệu đồng trở xuống."),
        chunk(TARGET, "Điều 8", "Khoản 5", "Điều 8. Nguyên tắc\n5. Hóa đơn: trên 500 triệu đồng."),
        chunk(SOURCE, "Điều 1", None, "Điều 1. Sửa đổi\n1. Sửa đổi cụm từ “500 triệu đồng” thành “01 tỷ đồng”.\n"
                                      "2. Sửa đổi khoản 5 Điều 8 như sau:\n“5. Hóa đơn: trên 01 tỷ đồng\n"
                                      "a) Đăng ký trong 30 ngày.\".\n3. Hiệu lực."),
        chunk("OTHER/TEST", "Điều 1", None, "Văn bản khác 500 triệu đồng."),
    ]


AMEND = (
    Amendment(TARGET, (("Điều 11", "Khoản 3"), ("Điều 8", "Khoản 1")), SOURCE, ("Điều 1", "Khoản 1"),
              old="500 triệu đồng", new="01 tỷ đồng"),
    Amendment(TARGET, (("Điều 8", "Khoản 5"),), SOURCE, ("Điều 1", "Khoản 2")),
)


def by_place(rows: list[dict]) -> dict:
    return {(r["doc_number"], r["article"], r["clause"]): r for r in rows}


def test_phrase_and_clause_amendments_apply_only_where_named():
    original = corpus()
    rows = by_place(apply_amendments(original, AMEND))

    art11 = rows[(TARGET, "Điều 11", None)]
    assert "1. Mức 500 triệu đồng cũ." in art11["text"]           # khoản 1 is not amended
    assert "3. Doanh thu trên 01 tỷ đồng thì kê khai." in art11["text"]   # matched across the line break
    assert art11["amended_by"] == "Khoản 1, Điều 1, 141/TEST"

    assert rows[(TARGET, "Điều 8", "Khoản 1")]["text"] == "Điều 8. Nguyên tắc\n1. Từ 01 tỷ đồng trở xuống."
    k5 = rows[(TARGET, "Điều 8", "Khoản 5")]
    assert k5["text"] == "Điều 8. Nguyên tắc\n5. Hóa đơn: trên 01 tỷ đồng\na) Đăng ký trong 30 ngày."  # heading kept
    assert k5["amended_by"] == "Khoản 2, Điều 1, 141/TEST"

    assert "amended_by" not in rows[(SOURCE, "Điều 1", None)]          # the amending decree is left as published
    assert rows[("OTHER/TEST", "Điều 1", None)]["text"] == "Văn bản khác 500 triệu đồng."
    assert "500 triệu đồng cũ" in original[0]["text"] and "amended_by" not in original[0]  # input rows untouched


def test_two_amended_clauses_in_one_chunk_get_one_tag():
    both = (Amendment(TARGET, (("Điều 11", "Khoản 1"), ("Điều 11", "Khoản 3")), SOURCE, ("Điều 1", "Khoản 1"),
                      old="500 triệu đồng", new="01 tỷ đồng"),)
    art11 = by_place(apply_amendments(corpus(), both))[(TARGET, "Điều 11", None)]
    assert "500 triệu" not in art11["text"] and art11["text"].count("01 tỷ đồng") == 2
    assert art11["amended_by"] == "Khoản 1, Điều 1, 141/TEST"


def test_amendment_that_cannot_apply_raises():
    with pytest.raises(AmendmentError, match="ingest both together"):    # amender missing from this ingest
        apply_amendments([r for r in corpus() if r["doc_number"] != SOURCE], AMEND)
    wrong_phrase = (Amendment(TARGET, (("Điều 11", "Khoản 2"),), SOURCE, ("Điều 1", "Khoản 1"),
                              old="500 triệu đồng", new="01 tỷ đồng"),)
    with pytest.raises(AmendmentError, match="not found"):               # khoản 2 has no such phrase
        apply_amendments(corpus(), wrong_phrase)
    missing_place = (Amendment(TARGET, (("Điều 99", None),), SOURCE, ("Điều 1", "Khoản 2")),)
    with pytest.raises(AmendmentError, match="not in the chunks"):
        apply_amendments(corpus(), missing_place)


def test_ingesting_unrelated_documents_needs_no_amender():
    rows = [r for r in corpus() if r["doc_number"] == "OTHER/TEST"]
    assert apply_amendments(rows, AMEND) == rows


def test_real_manifest_targets_nd68_threshold():
    """Guards the manifest itself: the 01 tỷ threshold of NĐ 141/2026 must reach NĐ 68 Điều 4."""
    threshold = next(a for a in AMENDMENTS if a.old == "500 triệu đồng")
    assert (threshold.target, threshold.source, threshold.new) == ("68/2026/NĐ-CP", "141/2026/NĐ-CP", "01 tỷ đồng")
    assert ("Điều 4", None) in threshold.places
