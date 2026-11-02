"""Week 4 / R1 step 3: embed chunks.jsonl with a local model, then test semantic search on real HKD questions.

Usage:  .venv/bin/python research/week4/embed_search.py ["your own question"]
Needs:  research/week4/out/chunks.jsonl from parse_chunk.py; GPU optional (falls back to CPU).
Output: out/embeddings.npy (row i = line i of chunks.jsonl), a token report, top-5 hits per question, hit@5 score.
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

import numpy as np
import torch
from sentence_transformers import SentenceTransformer

OUT = Path(__file__).parent / "out"
MODEL = "AITeamVN/Vietnamese_Embedding"
TRAINED_TOKENS = 2048   # fine-tune length on the model card; longer chunks still embed but may score worse

# Questions an HKD owner would ask, with the (doc, article) pairs that hold the answer. Clause is ignored.
EVAL = [
    ("Hộ kinh doanh có doanh thu dưới 1 tỷ đồng có phải nộp thuế giá trị gia tăng không?",
     {("141/2026/NĐ-CP", "Điều 1"), ("68/2026/NĐ-CP", "Điều 3")}),
    ("Hạn nộp tờ khai thuế theo quý là ngày nào?",
     {("68/2026/NĐ-CP", "Điều 8"), ("252/2026/NĐ-CP", "Điều 10")}),
    ("Thuế suất thuế thu nhập cá nhân đối với bán lẻ hàng hóa là bao nhiêu phần trăm?",
     {("253/2026/NĐ-CP", "Phụ lục")}),
    ("Những khoản chi phí nào được trừ khi tính thuế thu nhập cá nhân?",
     {("68/2026/NĐ-CP", "Điều 6")}),
    ("Hộ kinh doanh có bắt buộc dùng hóa đơn điện tử khởi tạo từ máy tính tiền không?",
     {("68/2026/NĐ-CP", "Điều 8"), ("141/2026/NĐ-CP", "Điều 1")}),
    ("Hộ kinh doanh mới bắt đầu kinh doanh thì thông báo doanh thu thế nào?",
     {("68/2026/NĐ-CP", "Điều 9")}),
    ("Chủ hộ kinh doanh nợ thuế bao nhiêu thì bị tạm hoãn xuất cảnh?",
     {("252/2026/NĐ-CP", "Điều 28")}),
    ("Số thuế phải nộp dưới 50.000 đồng có được miễn không?",
     {("252/2026/NĐ-CP", "Điều 32"), ("252/2026/NĐ-CP", "Điều 29")}),
    ("Trong thời gian tạm ngừng kinh doanh có phải nộp hồ sơ khai thuế không?",
     {("68/2026/NĐ-CP", "Điều 8"), ("252/2026/NĐ-CP", "Điều 7"), ("252/2026/NĐ-CP", "Điều 11")}),
    ("Doanh thu tính thuế thu nhập cá nhân của hộ kinh doanh gồm những khoản nào?",
     {("68/2026/NĐ-CP", "Điều 5")}),
]


def passage(c: dict) -> str:
    # Prefix the source so the vector also carries which decree it is; the stored text stays unchanged.
    return f"{c['doc_number']} - {c['doc_title']}\n{c['text']}"


def main() -> None:
    chunks = [json.loads(line) for line in (OUT / "chunks.jsonl").open()]
    device = "cuda" if torch.cuda.is_available() else "cpu"
    model = SentenceTransformer(MODEL, device=device)
    if device == "cuda":
        model.half()   # fp16 halves GPU memory (6 GB card); quality loss is negligible for retrieval

    texts = [passage(c) for c in chunks]
    tokens = [len(ids) for ids in model.tokenizer(texts)["input_ids"]]
    long = [(c["chunk_id"], n) for c, n in zip(chunks, tokens) if n > TRAINED_TOKENS]
    print(f"{len(chunks)} chunks on {device}; tokens max {max(tokens)}, median {sorted(tokens)[len(tokens) // 2]}")
    print(f"over {TRAINED_TOKENS} tokens: {long or 'none'}")

    vecs = model.encode(texts, batch_size=8, normalize_embeddings=True, show_progress_bar=True)
    assert vecs.shape == (len(chunks), 1024) and np.allclose(np.linalg.norm(vecs, axis=1), 1, atol=1e-2)
    np.save(OUT / "embeddings.npy", vecs.astype(np.float32))

    questions = [(q, set()) for q in sys.argv[1:]] or EVAL
    hits = 0
    for q, expected in questions:
        scores = vecs @ model.encode(q, normalize_embeddings=True)   # cosine, since both sides are unit vectors
        top = np.argsort(-scores)[:5]
        found = any((chunks[i]["doc_number"], chunks[i]["article"]) in expected for i in top)
        hits += found
        mark = "" if not expected else ("  HIT" if found else "  MISS")
        print(f"\nQ: {q}{mark}")
        for i in top:
            c = chunks[i]
            print(f"  {scores[i]:.3f}  {c['doc_number']:15} {c['article']:8} {c['clause'] or '':9} "
                  f"{c['text'].splitlines()[0][:70]}")
    if questions is EVAL:
        print(f"\nhit@5: {hits}/{len(EVAL)}")


if __name__ == "__main__":
    main()
