# AgenticResearch — Trợ lý AI cho PosTax (M13)

Nghiên cứu và triển khai song song mô hình **Agentic AI** cho module M13 (Trợ lý AI), ánh xạ từ kiến trúc kinden-me-rag (LangGraph).

| Thư mục | Nội dung |
|---|---|
| `research/weekN/` | Bài tập theo tuần của lộ trình học, mỗi file tự kiểm bằng `assert` |

## Chạy

```bash
cd AgenticResearch
python3 -m venv .venv && .venv/bin/pip install -r requirements.txt   # lần đầu
.venv/bin/python research/week1/postax_week1_graph.py
.venv/bin/python research/week4/parse_chunk.py   # cần poppler (pdftotext); ghi research/week4/out/chunks.jsonl
.venv/bin/python research/week4/embed_search.py ["câu hỏi"]  # embed bằng AITeamVN/Vietnamese_Embedding (tải ~2,3 GB lần đầu), thử tìm kiếm
```

Thư mục này độc lập với `backend/`: có `requirements.txt` và venv riêng. Khi tới phase P1, phần tích hợp vào API sẽ thành module `backend/app/modules/ai/` theo spec M13.
