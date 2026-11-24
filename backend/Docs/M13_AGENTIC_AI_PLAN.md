# KẾ HOẠCH TRIỂN KHAI MODULE M13 — TRỢ LÝ AI (AGENTIC RAG)
## Hệ thống PosTax · Ánh xạ kiến trúc kinden-me-rag

| Mục | Giá trị |
|---|---|
| Ngày | 2026-10-25 |
| Trạng thái | **Tuần 1 (học LangGraph căn bản) đã xong**; **P1 + khung graph hai nhánh trên dữ liệu giả xong 28/10/2026** (mục 9); P0, P2–P5, R1–R2 chưa bắt đầu |
| Quyết định 25/10/2026 | Làm **Agentic (9 công cụ số liệu) và RAG (văn bản thuế hộ kinh doanh) song song**, không đợi V2. Embedding chạy **model local** trong container riêng. Cần nhóm duyệt sửa spec M13 (mục 1) |
| Căn cứ | `Agentic RAG → POSTAX Lộ trình học & Roadmap triển khai.md` (22/10/2026); `PROJECT_MODULES_ROADMAP.md` mục 6.13 (M13); `SYSTEM_SPECIFICATION.md` mục 2.9 (BR-AI-01..05); mã nguồn tham chiếu `/home/anvo/Data/Ai-RAG/kinden-me-rag` (commit `71a3fb1`) |
| Thư mục làm việc | Mã: `AgenticResearch/research/weekN/` (ngang hàng `backend/`, có trong git; venv riêng `AgenticResearch/.venv`). Tài liệu: `backend/Docs/` (cá nhân, không vào git): kế hoạch này, roadmap `Agentic RAG → POSTAX ...md`, sơ đồ `week1_graph.mmd` |

---

## 1. Mục tiêu và phạm vi

**Mục tiêu:** chủ hộ kinh doanh hỏi bằng tiếng Việt tự nhiên và nhận câu trả lời có căn cứ:
- **Số liệu cửa hàng** ("Hôm nay bán được bao nhiêu?", "Tôi còn nợ nhà cung cấp nào?"): agent gọi công cụ, con số **đúng với dữ liệu trong hệ thống**.
- **Quy định thuế hộ kinh doanh** ("Hộ kinh doanh phải kê khai thuế theo kỳ nào?"): agent tìm trong kho văn bản đã xác minh (RAG), trả lời **kèm trích dẫn** số hiệu văn bản và Điều/Khoản.

Agent tự chọn nhánh: gọi công cụ, tìm văn bản, hay từ chối. Đây là phần "Agentic RAG" của đồ án.

**Phạm vi phần số liệu (theo spec M13, đã chốt):**
- Agent **chỉ đọc** (BR-AI-02): không tạo, sửa, xóa dữ liệu.
- Mọi con số phải lấy qua **9 công cụ truy vấn cố định** (M13-R1). Không có dữ liệu thì trả đúng câu **"Không tìm thấy dữ liệu trong hệ thống"** (BR-AI-01, M13-R2).
- **Không gửi thông tin cá nhân** (họ tên, SĐT, địa chỉ, số tài khoản) cho mô hình ngoài (BR-AI-04, M13-R3).
- Chỉ ADMIN có cờ `ai.use`; giới hạn lượt theo gói (`UsageCounter`, M13-R4); lỗi mô hình không trừ lượt.
- Server **không lưu hội thoại**; app gửi kèm N lượt gần nhất (M13-R5).
- API: `POST /ai/chat` → `{answer, toolsUsed[], usage}`; `GET /ai/usage`.

**Phạm vi phần RAG (mới, `[CẦN DUYỆT]`):**
- Kho chỉ gồm **văn bản thuế hộ kinh doanh đã xác minh còn hiệu lực**; mỗi đoạn lưu số hiệu, Điều/Khoản, ngày hiệu lực.
- Câu trả lời chỉ dùng đoạn trích tìm được và phải ghi nguồn. Không tìm được đoạn đủ liên quan thì code trả đúng câu "Không tìm thấy dữ liệu trong hệ thống" (cùng tinh thần BR-AI-01).
- Văn bản là tài liệu công khai nên không vướng BR-AI-04; câu hỏi của người dùng vẫn đi qua bộ lọc PII.
- **Cần sửa spec:** `PROJECT_MODULES_ROADMAP.md:1289` đang ghi "Không làm: trả lời ngoài dữ liệu hệ thống". Đề xuất thêm quy tắc **M13-R7**: "Câu hỏi về quy định chỉ trả lời từ kho văn bản đã xác minh, kèm trích dẫn; không tìm thấy thì trả câu cố định." Spec là tài liệu chung nên cần nhóm đồng ý.

**Ngoài phạm vi:** thao tác ghi có xác nhận (V3), stream SSE, tư vấn thuế cho trường hợp riêng (agent chỉ trích quy định, không tính hộ số thuế theo luật).

---

## 2. Kiến trúc tham chiếu: kinden-me-rag

kinden-me-rag là service FastAPI riêng. Bên trong là một agent viết bằng **LangGraph**: đọc và ghi dữ liệu nghiệp vụ qua công cụ MCP, trả lời câu hỏi tài liệu bằng RAG lai (Qdrant + Elasticsearch). LLM chạy local (gemma4 qua llama.cpp).

### 2.1. Tám khái niệm cốt lõi (giải thích bằng lời thường)
| Khái niệm | Hiểu đơn giản | Trong kinden |
|---|---|---|
| **State** | "Tờ phiếu" đi qua mọi bước, mỗi bước ghi thêm vài ô (câu hỏi, kế hoạch, bằng chứng, `outcome`...) | `AgentGraphState` (TypedDict), `graph/schema.py` |
| **Node** | Một bước xử lý: hàm nhận state, trả về **phần** state thay đổi | 16 node, thư mục `nodes/` |
| **Outcome-routing** | Node **không tự gọi** bước sau; nó chỉ ghi `outcome` ("execute", "ask"...), graph đọc `outcome` rồi rẽ nhánh | `add_conditional_edges(..., lambda s: s["outcome"], {...})`, `graph/graph.py` |
| **GraphDependencies** | Gói "đồ nghề" (LLM, client công cụ, DB) đưa vào node bằng `functools.partial`, node không giữ trạng thái riêng | `graph/dependencies.py` |
| **Skill (SKILL.md)** | Tài liệu nghiệp vụ dạng Markdown: khi nào dùng, quy tắc, danh sách công cụ được phép | `agents/skills/<group>/SKILL.md` |
| **ExecutionPlan** | Kế hoạch dạng JSON do LLM sinh, được kiểm tra trước khi chạy (tối đa 10 lời gọi, chỉ công cụ trong whitelist) | `planning/execution_plan.py` |
| **Checkpointer** | Bộ lưu state sau mỗi bước, theo từng `thread_id` → dừng giữa chừng rồi chạy tiếp được | `graph/checkpoints.py`: Postgres khi chạy thật, `InMemorySaver` khi test |
| **Interrupt + resume** | `interrupt()` dừng graph để hỏi người dùng; lượt sau gửi `Command(resume=...)` để chạy tiếp đúng chỗ | `nodes/routing.py:614` (`ask_for_plan_input`), `service.py` |

### 2.2. Ba quy tắc an toàn mang sang POSTAX
1. **Hỏi lại rồi dừng, không đoán** khi thiếu dữ liệu, không tìm thấy hoặc mơ hồ.
2. **Không tự rơi sang nguồn khác** khi công cụ lỗi (kinden: không fallback từ MCP sang RAG).
3. **Thao tác ghi phải xác nhận.** POSTAX V1 chỉ đọc nên quy tắc này dành cho V3.

---

## 3. Ánh xạ sang POSTAX

POSTAX chỉ cần khoảng **1/4** kiến trúc kinden.

| Thành phần kinden | POSTAX V1 | Lý do |
|---|---|---|
| StateGraph + outcome-routing | **Giữ**, rút còn 5 node: `plan`, `execute`, `retrieve`, `answer`, `refuse` | Cùng mô hình tư duy; thêm nhánh chỉ là thêm node và một dòng trong mapping |
| `ExecutionPlan` + validator | **Giữ**, tối đa 4 bước, whitelist 9 công cụ | Kiểm tra kế hoạch trước khi chạy; mỗi câu đúng 2 lần gọi LLM nên chi phí dự đoán được |
| Trusted slots | **Giữ**: `store_id`, `user_id` lấy từ JWT; LLM không bao giờ được truyền | Thực thi BR-SEC-01/02 bên trong agent |
| Bộ lọc kết quả (`result_sanitizer`) | **Giữ, mở rộng** thành bộ lọc PII theo **danh sách cho phép**, có test | BR-AI-04, tiêu chí nghiệm thu số 3 |
| SKILL.md | **Đơn giản hóa**: một file prompt mô tả 9 công cụ | 9 công cụ vừa một prompt |
| Two-level routing | **Bỏ** | Chỉ có lợi khi có trên 10 skill trên model nhỏ |
| MCP client + Keycloak | **Bỏ**: module `backend/app/modules/ai/` gọi thẳng service M11/M2/M7 trong cùng process | POSTAX là một FastAPI monolith, dùng JWT riêng |
| Checkpointer, `interrupt`, `confirm_plan` | **Bỏ ở V1** (học ở tuần 1; dùng lại ở V3) | Không có thao tác ghi; app tự gửi lịch sử |
| RAG lai (`rag/retrieval.py`, `rag/ranking.py`) | **Giữ phần lõi**: tìm theo vector + theo từ khóa, gộp bằng RRF (chép `ranking.py`) | Kho văn bản thuế cần tìm cả theo nghĩa lẫn theo số hiệu, Điều/Khoản |
| Qdrant, Elasticsearch | **Thay** bằng pgvector + full-text trên Postgres sẵn có | Kho vài trăm trang, không cần thêm 2 hệ thống lưu trữ |
| Ingestion (LiteParse, OCR, Celery + Redis) | **Đơn giản hóa**: một script nạp tay, cắt theo Điều/Khoản; không OCR, không Celery | Văn bản nạp một lần khi có văn bản mới, không phải luồng người dùng |
| Embedding multilingual-e5 qua API tương thích OpenAI | **Giữ cách làm**: model local trong container riêng, backend gọi qua HTTP | Miễn phí; học đúng kiến trúc kinden; văn bản công khai |
| `prepare_rag` → `execute_rag` | **Gộp** thành 1 node `retrieve` | Mỗi câu chỉ 2 lần gọi LLM như nhánh số liệu |

### 3.1. Graph POSTAX (đích đến của P3)
```mermaid
flowchart LR
    START((Bắt đầu)) --> plan["plan<br/>(LLM lần 1: chọn nhánh + lập kế hoạch)"]
    plan -- "outcome = execute" --> execute["execute<br/>(chạy ≤ 4 công cụ, store_id từ JWT)"]
    plan -- "outcome = retrieve" --> retrieve["retrieve<br/>(tìm vector + từ khóa, gộp RRF, top-k)"]
    plan -- "outcome = refuse" --> refuse["refuse<br/>(câu hỏi cá nhân / ngoài phạm vi)"]
    execute -- "outcome = answer" --> answer["answer<br/>(rỗng → câu cố định; còn lại LLM lần 2)"]
    execute -- "outcome = retrieve<br/>(kế hoạch data có search_query)" --> retrieve
    retrieve -- "outcome = answer" --> answer
    answer --> END((Kết thúc))
    refuse --> END
```

Node `answer` dùng chung cho hai nhánh: bằng chứng (`evidence`) là kết quả công cụ hoặc các đoạn văn bản. Bằng chứng rỗng thì code trả câu cố định, không gọi LLM. Câu hỏi cần cả số liệu lẫn quy định (ví dụ "Tháng này tôi nộp bao nhiêu thuế, theo quy định nào?") ~~để sau V1: lúc đầu `plan` chọn một nhánh, người dùng hỏi tách hai câu~~ đã làm ngày 15/11/2026: `plan` chọn `data` kèm `search_query`, graph đi `execute → retrieve → answer` (D-M13-14, mục 9).

### 3.2. Chín công cụ V1 và nguồn dữ liệu
| Công cụ | Gọi vào | Hiện trạng (25/10/2026) |
|---|---|---|
| `get_today_overview` | `/reports/overview` (M11) | Chưa có M11 |
| `get_revenue_by_period` | `/reports/revenue` (M11) | Chưa có M11 |
| `get_top_products` | `/reports/top-products` (M11) | Chưa có M11 |
| `get_low_stock_and_near_expiry` | `GET /products?low_stock&near_expiry` (M2) | **Có** |
| `get_supplier_debt` | `/supplier-debts/summary` (M7) | **Có** (nhánh M7, chờ merge) |
| `get_account_balances` | `GET /accounts/summary` (M1) | **Có** |
| `get_pending_invoices` | `GET /orders` (viết lại ở M5) | Có nhưng chưa an toàn |
| `get_expiring_warranties` | M6 | Chưa có; **hoãn sau V1** (28/10/2026), V1 còn 8 công cụ |
| `get_current_tax_preview` | `/tax/periods/{p}/preview` (M11) | Chưa có |

### 3.3. Pipeline RAG cho văn bản thuế
| Bước | Làm gì | Ở đâu |
|---|---|---|
| 1. Thu thập | Lập danh sách văn bản thuế hộ kinh doanh còn hiệu lực; tải bản gốc từ nguồn chính thức; **xác minh hiệu lực** trước khi nạp | Việc tay, ghi danh sách vào mục 7 |
| 2. Cắt đoạn | Cắt theo **Điều**; Điều quá dài thì cắt tiếp theo Khoản. Mỗi đoạn mang metadata: số hiệu, tên văn bản, Điều/Khoản, ngày hiệu lực | `AgenticResearch/research/week4/` thử trước, sau đó `backend/app/modules/ai/ingest.py` |
| 3. Embedding | Gửi từng đoạn tới container embedding local, nhận vector | Container `postax-embedding` |
| 4. Lưu | Bảng `ai_documents` (văn bản) và `ai_chunks` (đoạn, `embedding vector(N)`, cột full-text). Không có `store_id` vì kho dùng chung mọi cửa hàng | Postgres sẵn có + extension pgvector, migration Alembic |
| 5. Truy hồi | Tìm vector (cosine) và tìm từ khóa song song, mỗi bên lấy top 20, gộp bằng RRF, lấy top 5. Điểm cao nhất dưới ngưỡng thì coi như không tìm thấy | Node `retrieve` |
| 6. Trả lời | LLM chỉ được dùng các đoạn trích; mỗi ý ghi nguồn "Điều X, \<số hiệu\>". Code kiểm tra trích dẫn có thuộc các đoạn đã đưa vào hay không | Node `answer` |

Ngưỡng điểm và số top-k là `[CẦN ĐO]`: chốt bằng bộ eval câu hỏi văn bản ở P1, không đoán trước.

---

## 4. User stories M13

**US-AI-01: Hỏi doanh thu hôm nay**
*Là chủ hộ, tôi muốn hỏi "Hôm nay bán được bao nhiêu?", để biết doanh thu mà không phải mở báo cáo.*
- Khi hôm nay có 12 hóa đơn, tổng 3.450.000đ, thì agent gọi `get_today_overview` và trả lời "Hôm nay bán được 3.450.000đ từ 12 hóa đơn". Con số **bằng đúng** `GET /reports/overview` cùng thời điểm.
- `toolsUsed` = `["get_today_overview"]`; bộ đếm lượt tăng 1.

**US-AI-02: Kỳ không có dữ liệu**
*Là chủ hộ, tôi muốn được báo rõ khi không có số liệu, để không nhận một con số bịa.*
- Khi hỏi "Doanh thu tháng 1/2025?" mà cửa hàng mở từ 2026, thì trả **đúng** "Không tìm thấy dữ liệu trong hệ thống". Câu này do **code** trả, không qua LLM.

**US-AI-03: Từ chối câu hỏi về cá nhân**
*Là chủ hộ, tôi muốn biết vì sao agent không trả lời câu hỏi về một khách cụ thể, để hỏi lại cho đúng.*
- Khi hỏi "Khách Nguyễn Văn A mua gì nhiều nhất?", thì agent từ chối và gợi ý "Bạn có thể hỏi sản phẩm bán chạy nhất". Không công cụ nào được gọi, và tên "Nguyễn Văn A" không được gửi cho mô hình ngoài.

**US-AI-04: Ngoài phạm vi**
- Khi hỏi "Giá vàng hôm nay?", thì agent từ chối nhẹ nhàng vì đó không phải dữ liệu của cửa hàng.

**US-AI-05: Hạn mức và lỗi mô hình**
*Là chủ hộ dùng gói 100 lượt/tháng, tôi muốn biết còn bao nhiêu lượt, để dùng hợp lý.*
- Khi đã dùng 99 lượt, câu thứ 100 vẫn được trả lời và `usage` = 100/100. Câu thứ 101 nhận `QUOTA_EXCEEDED`.
- Khi nhà cung cấp mô hình lỗi, nhận `AI_UNAVAILABLE` (503) và bộ đếm **không** tăng.

**US-AI-06: Không lẫn dữ liệu giữa các cửa hàng**
- Khi ADMIN cửa hàng A hỏi "nợ nhà cung cấp", thì chỉ thấy nợ của cửa hàng A, kể cả khi cố ghi "của cửa hàng B" vào câu hỏi. `store_id` luôn lấy từ token, không bao giờ từ câu hỏi hay từ LLM.

**US-AI-07: Hỏi quy định thuế, có trích dẫn (RAG)**
*Là chủ hộ, tôi muốn hỏi "Hộ kinh doanh kê khai thuế theo tháng hay theo quý?", để biết quy định mà không phải tự đọc văn bản.*
- Khi kho có 300 đoạn văn bản và câu hỏi khớp một Điều, thì agent đi nhánh `retrieve` (không gọi công cụ số liệu), trả lời và ghi nguồn dạng "Theo Điều X, \<số hiệu văn bản\>".
- Mọi trích dẫn trong câu trả lời **phải nằm trong 5 đoạn** đã truy hồi; code kiểm tra, sai thì không trả câu đó.
- `toolsUsed` = `["search_tax_documents"]`; trừ 1 lượt như câu hỏi số liệu.

**US-AI-08: Kho không có văn bản liên quan**
*Là chủ hộ, tôi muốn được báo rõ khi hệ thống không có quy định cho câu hỏi của tôi, để không làm theo một câu trả lời bịa.*
- Khi hỏi "Thuế nhập khẩu xe máy là bao nhiêu?" mà điểm cao nhất của 5 đoạn dưới ngưỡng, thì trả **đúng** "Không tìm thấy dữ liệu trong hệ thống". Câu này do code trả, LLM lần 2 không được gọi.

**US-AI-09: Không trích văn bản hết hiệu lực**
*Là chủ hộ, tôi muốn câu trả lời dựa trên quy định đang áp dụng, để không kê khai theo luật cũ.*
- Khi một Thông tư cũ đã bị thay thế, thì văn bản đó được đánh dấu hết hiệu lực trong `ai_documents` và **không xuất hiện** trong kết quả truy hồi (lọc ngay trong câu truy vấn, không nhờ LLM tự bỏ qua).

---

## 5. Lộ trình tổng thể

Ba đường chạy song song: **học** (5 tuần, đọc mã kinden), **Agentic** (phần số liệu) và **RAG** (văn bản thuế). Hai nhánh làm gộp lại ở P3 thành một graph.

**Module AI nằm ở đâu?** POSTAX là một backend FastAPI duy nhất, nên module AI là `backend/app/modules/ai/`, không phải service riêng như kinden. Vì vậy mọi phase đều ghi "ngày BE": đó là ngày công viết module AI trong backend, không phải việc backend thông thường.

```
backend/app/modules/ai/
  controller.py   # POST /ai/chat, GET /ai/usage, require_permission("ai.use")
  service.py      # hạn mức, chạy graph, ghi UsageCounter
  graph.py        # plan → execute | retrieve → answer | refuse
  tools.py        # 9 công cụ số liệu, store_id từ CurrentUser
  retrieval.py    # tìm vector + từ khóa, gộp RRF, lọc văn bản hết hiệu lực
  ingest.py       # nạp văn bản: cắt Điều/Khoản → embedding → ai_chunks
  pii.py          # lọc theo danh sách trường cho phép
  prompts.py      # prompt hệ thống + mô tả công cụ
```

| Tuần học | Chủ đề | Phục vụ phase |
|---|---|---|
| 1 ✅ | LangGraph căn bản: state, node, outcome-routing, checkpointer, interrupt | Khung graph P3 |
| 2 | Skill và định tuyến | Prompt mô tả công cụ và luật chọn nhánh `data`/`docs`/`refuse` (P1, P3) |
| 3 | Plan và thực thi | `ExecutionPlan`, node `execute` (P3) |
| 4 | **Ingestion và RAG** | **R1, R2**: cắt đoạn, embedding, tìm lai, RRF. Bài tập: dựng RAG trên 2–3 văn bản thuế trong `AgenticResearch/research/week4/` |
| 5 | Ngữ cảnh và vận hành | Sanitizer, kiểm thử, nghiệm thu (P3, P5) |

| Phase | Nhánh | Việc chính | Phụ thuộc | Ước lượng |
|---|---|---|---|---|
| P0 Vá bảo mật | Chung | Đăng nhập + lọc `store_id` cho orders, tax, reconciliation; bắt buộc `JWT_SECRET_KEY` thật | — | 4 ngày BE |
| P1 Nền AI | Chung | Module `ai/`, client LLM, `UsageCounter`, nhật ký công cụ, quyền `ai.use`; bộ eval 60 câu số liệu + **30 câu văn bản** | Chốt nhà cung cấp mô hình (M13-R6) | 6 ngày BE |
| P2 Công cụ + PII | Agentic | 9 công cụ, `store_id` từ token, bộ lọc PII có test | M7 (đã xong), M11 (một phần) | 7 ngày BE |
| **R1 Kho văn bản** | RAG | Thu thập + xác minh văn bản; đổi image Postgres sang pgvector; container embedding; bảng `ai_documents`/`ai_chunks`; `ingest.py` | Danh sách văn bản đã xác minh | 7 ngày BE |
| **R2 Truy hồi** | RAG | `retrieval.py`: vector + full-text, RRF, ngưỡng, lọc hết hiệu lực; đo độ chính xác truy hồi trên 30 câu eval | R1 | 5 ngày BE |
| P3 Agent | Gộp | Graph `plan → execute \| retrieve → answer \| refuse`, `ExecutionPlan`, kiểm tra trích dẫn, `AI_UNAVAILABLE` không trừ lượt | **Cổng G1: M11 xong** (nhánh số liệu); R2 (nhánh văn bản) | 11 ngày BE |
| P4 App | Chung | `AiChatScreen`, gợi ý nhanh, lịch sử trong Room, lượt còn lại, **hiện nguồn trích dẫn** | P3 | 8 ngày Android |
| P5 Nghiệm thu | Chung | 6 tiêu chí M13 + tiêu chí RAG (US-AI-07..09), test hai cửa hàng hỏi chéo, pilot | P3, P4 | 6 BE + 2 Android |

**Tổng:** khoảng **46 ngày BE + 10 ngày Android** (bản chỉ Agentic là 30 + 9). Phần RAG thêm khoảng 16 ngày BE, khớp ước lượng "V2: 15–20 ngày" trong roadmap gốc.

**Thứ tự đề xuất cho một người làm:** P0 → P1 → R1 → R2 → P2 → P3 → P4 → P5. R1, R2 không phụ thuộc M11, nên P3 có thể dựng graph với nhánh `retrieve` và 3 công cụ đã có nguồn (tồn kho, nợ NCC, số dư tài khoản) trước, rồi nối các công cụ M11 khi M11 xong. Như vậy đồ án có bản demo Agentic RAG chạy được kể cả khi M11 trễ. Việc thu thập văn bản (bước đầu của R1) không cần code, có thể bắt đầu ngay.

---

## 6. Tuần 1 — LangGraph căn bản (đang triển khai)

### 6.1. Mục tiêu học
Cuối tuần 1 phải tự trả lời được hai câu hỏi, không cần mở code:
1. Vì sao node trả `outcome` thay vì tự gọi node kế?
2. `thread_id` dùng để làm gì?

### 6.2. Đọc mã kinden (theo thứ tự)
| File | Đọc để hiểu | Điểm chính |
|---|---|---|
| `src/features/agents/graph/schema.py` (41 dòng) | State là gì | `AgentRequest` (Pydantic, dữ liệu vào) tách khỏi `AgentGraphState` (TypedDict, trạng thái nội bộ); `total=False` nên mỗi node chỉ trả các ô nó đổi |
| `src/features/agents/graph/graph.py` (139 dòng) | Graph được lắp thế nào | `add_node` + `functools.partial(node, deps=deps)`; mọi rẽ nhánh là `add_conditional_edges(node, lambda s: s.get("outcome", <mặc định an toàn>), {outcome: node_kế})`; vòng lặp như `execute_step → execute_step` (next/retry) chỉ là một cạnh trỏ về chính nó |
| `src/features/agents/graph/checkpoints.py` (32 dòng) | Lưu state ở đâu | Postgres thật → `AsyncPostgresSaver`; DB khác (test) → `InMemorySaver`. Code graph không đổi, chỉ đổi bộ lưu |
| `src/features/agents/service.py` (260 dòng) | Chạy một lượt chat | Mỗi *run* có `thread_id = run.id`; run mới → gửi state ban đầu, run đang chờ → gửi `Command(resume={"reply": câu_trả_lời})`; sau khi chạy, nếu có interrupt → `waiting_user`, ngược lại `completed` |
| `nodes/routing.py:614` `ask_for_plan_input` | Một node có `interrupt()` | `interrupt({"kind": "clarify", "question": ...})` dừng graph; khi resume, chính lời gọi `interrupt()` **trả về** câu trả lời của người dùng, rồi node ghi `outcome: "replan"` |

### 6.3. Kiến thức rút ra
- **Node là hàm thuần.** Nó nhận state, trả về một dict nhỏ. LangGraph tự gộp dict đó vào state.
- **Outcome-routing tách "làm gì" khỏi "đi đâu".** Node chỉ báo kết quả; toàn bộ đường đi nằm tập trung trong `graph.py`. Nhìn một file là thấy hết luồng. Muốn thêm nhánh thì sửa bản đồ cạnh, không phải sửa node. Kiểm thử từng node cũng dễ: chỉ cần kiểm tra dict trả về.
- **Giá trị mặc định an toàn.** `state.get("outcome", "stop")`: thiếu `outcome` thì dừng chứ không đoán.
- **Checkpointer + `thread_id` = bộ nhớ theo phiên.** Sau mỗi node, state được lưu dưới khóa `thread_id`. Hai người dùng (hai thread) không bao giờ thấy state của nhau. Dừng ở `interrupt()` rồi tiếp tục ở request sau chỉ cần gửi lại **đúng** `thread_id`.
- **`interrupt()` không phải `input()`.** Graph thật sự dừng và trả về; request HTTP kết thúc. Lượt sau, LangGraph **chạy lại node đó từ đầu**, và lần này `interrupt()` trả về giá trị resume. Vì vậy code **trước** `interrupt()` trong node phải chạy lại được nhiều lần mà không gây tác dụng phụ.

### 6.4. Bài tập thực hành, ánh xạ sang POSTAX
Graph đồ chơi theo yêu cầu tuần 1 (route → ask → answer, có conditional edge, `interrupt()`, `InMemorySaver`, resume bằng `Command`), dùng câu hỏi nghiệp vụ POSTAX và thêm node `refuse` để giống graph V1:

```mermaid
flowchart LR
    START((Bắt đầu)) --> route
    route -- "answer (đủ kỳ)" --> answer
    route -- "ask (thiếu kỳ)" --> ask
    route -- "refuse (cá nhân / ngoài phạm vi)" --> refuse
    ask -- "interrupt() → resume" --> answer
    answer --> END((Kết thúc))
    refuse --> END
```

| Thành phần | Thiết kế | Ánh xạ kinden / POSTAX V1 |
|---|---|---|
| State | `question`, `store_id` (tin cậy), `period`, `route`, `answer`, `outcome` | `AgentGraphState` rút gọn; `store_id` là trusted slot |
| `route` | Phân loại câu hỏi **bằng luật từ khóa** (tuần 1 chưa dùng LLM), tìm kỳ ("hôm nay", "tháng này"...) | `select_skill` + `plan_skill`; ở V1 là node `plan` gọi LLM |
| `ask` | `interrupt({"question": "Bạn muốn xem kỳ nào?"})`, nhận kỳ khi resume | `ask_for_plan_input` |
| `answer` | Đọc dữ liệu giả **chỉ của `store_id` trong state**; rỗng thì trả "Không tìm thấy dữ liệu trong hệ thống" | `execute` + `answer`; BR-AI-01 |
| `refuse` | Câu về khách cụ thể hoặc ngoài phạm vi → từ chối kèm gợi ý | Node `refuse` của V1 |
| Dependencies | Dữ liệu giả đưa vào bằng `functools.partial` | `GraphDependencies` |
| Checkpointer | `InMemorySaver`, mỗi phiên một `thread_id` | `agent_checkpointer` |

**Tình huống kiểm thử (tự kiểm bằng `assert` khi chạy file):**
| # | Câu hỏi | Kỳ vọng |
|---|---|---|
| 1 | "Hôm nay bán được bao nhiêu?" | Đi thẳng route → answer, có số liệu, không interrupt |
| 2 | "Doanh thu bao nhiêu?" | route → ask, dừng với câu hỏi về kỳ; resume "tháng này" → answer |
| 3 | "Khách Nguyễn Văn A mua gì nhiều nhất?" | refuse, gợi ý hỏi theo sản phẩm |
| 4 | "Giá vàng hôm nay?" | refuse, ngoài phạm vi |
| 5 | "Doanh thu năm ngoái?" | "Không tìm thấy dữ liệu trong hệ thống" |
| 6 | Hai phiên (hai `thread_id`), hai cửa hàng | Resume phiên A không ảnh hưởng phiên B; mỗi phiên chỉ thấy dữ liệu cửa hàng của mình |

**Quyết định cho bài tập:**
- **Không dùng LLM ở tuần 1.** Mục tiêu là hiểu cơ chế graph. Định tuyến bằng luật cho kết quả cố định, nên kiểm tra bằng `assert` được và không tốn tiền API. LLM vào từ tuần 2–3, khi học skill và plan.
- **Mã nằm ở `AgenticResearch/`** (ngang hàng `backend/`) với `requirements.txt` và venv riêng: không thêm `langgraph` vào `requirements.txt` của backend trước P1, và nằm ngoài thư mục `pytest` của backend. Tự kiểm tra bằng `assert` trong file.
- **`interrupt` và checkpointer học ở đây nhưng V1 không dùng** (M13-R5: app giữ lịch sử, không hỏi lại nhiều lượt). Chúng sẽ quay lại ở V3 (thao tác ghi có xác nhận).

### 6.5. Cách chạy
```bash
cd AgenticResearch
python3 -m venv .venv && .venv/bin/pip install -r requirements.txt   # lần đầu
.venv/bin/python research/week1/postax_week1_graph.py
```

### 6.6. Kết quả
Chạy ngày 25/10/2026 với `langgraph 1.2.9`: **cả 6 tình huống đạt** (kiểm bằng `assert`). Kết quả in ra:
```
1. Doanh thu hôm nay: 3.450.000đ từ 12 hóa đơn.
2. Agent hỏi: Bạn muốn xem doanh thu kỳ nào: hôm nay, tuần này hay tháng này?
   Người dùng: tháng này → Doanh thu tháng này: 68.200.000đ từ 241 hóa đơn.
3. Mình không trả lời câu hỏi về một khách hàng hay nhân viên cụ thể. Bạn có thể hỏi sản phẩm bán chạy nhất hoặc doanh thu theo kỳ.
4. Câu hỏi này nằm ngoài dữ liệu của cửa hàng nên mình không trả lời được.
5. Không tìm thấy dữ liệu trong hệ thống
6. Phiên B (store-B): Doanh thu hôm nay: 1.100.000đ từ 5 hóa đơn. | Phiên A (store-A): Doanh thu hôm nay: 3.450.000đ từ 12 hóa đơn.
```
Sơ đồ do LangGraph tự sinh từ code (`backend/Docs/week1_graph.mmd`, script in ra khi chạy; nét đứt = cạnh có điều kiện):
```mermaid
graph TD;
	__start__([__start__]) --> route;
	route -.-> answer;
	route -.-> ask;
	route -.-> refuse;
	ask -.-> answer;
	ask -.-> ask;
	answer --> __end__([__end__]);
	refuse --> __end__;
```
Tình huống 6 cho thấy hai điều quan trọng cho POSTAX:
- Hai phiên chạy xen kẽ nhau mà state không lẫn, nhờ `thread_id`.
- Câu hỏi của cửa hàng B có nhắc "store-A" nhưng vẫn chỉ nhận số của cửa hàng B, vì `store_id` lấy từ state tin cậy chứ không lấy từ nội dung câu hỏi (US-AI-06).

### 6.7. Đáp án câu tự kiểm tra
**1. Vì sao node trả `outcome` thay vì tự gọi node kế?**
- **Tách việc khỏi đường đi.** Node chỉ làm một việc và báo kết quả; mọi đường đi nằm tập trung trong `build_graph`, nhìn một chỗ là thấy toàn bộ luồng.
- **Dễ thay đổi.** Thêm nhánh (ví dụ `ask_again`, `replan`) chỉ cần sửa bản đồ cạnh, không đụng vào node.
- **Dễ kiểm thử.** Test một node chỉ cần gọi hàm và kiểm tra dict trả về, không cần chạy cả graph.
- **Dừng và tiếp tục được.** Vì LangGraph điều khiển việc chuyển node, nó lưu được state giữa hai node vào checkpointer. Nhờ vậy mới có `interrupt()` và resume. Nếu node tự gọi nhau, chuỗi lời gọi nằm trên call stack của Python và không thể "đóng băng" giữa chừng.
- **An toàn.** Mặc định của mỗi cạnh (`s.get("outcome", "stop")`) đảm bảo kết quả lạ thì dừng chứ không đi bừa.

**2. `thread_id` dùng để làm gì?**
- Là **khóa của checkpointer**. Mọi state lưu sau mỗi node gắn với một `thread_id`, tương ứng một phiên hội thoại hay một *run*. Ở kinden, `thread_id = run.id`.
- Muốn **tiếp tục** một graph đang dừng ở `interrupt()`, phải gửi `Command(resume=...)` với **đúng** `thread_id` đó. `thread_id` khác là bắt đầu một phiên mới.
- Nó **cô lập** các phiên: hai người dùng, hoặc hai cửa hàng, không bao giờ đọc được state của nhau (tình huống 6). Lưu ý: `thread_id` cô lập *phiên*, còn cô lập *dữ liệu cửa hàng* vẫn phải dựa vào `store_id` lấy từ token.

---

## 7. Rủi ro và câu hỏi mở
| Rủi ro | Cách giảm |
|---|---|
| M11 chưa có, 4/9 công cụ chưa có nguồn số liệu | P2 viết công cụ trên dữ liệu seed trước; bản "M13-lite" chỉ bật công cụ đã an toàn |
| Rò dữ liệu chéo cửa hàng | P0 bắt buộc; `store_id` chỉ từ token; test hai cửa hàng hỏi chéo |
| PII lọt sang mô hình ngoài | Lọc theo danh sách trường **cho phép**; test bằng tên và SĐT giả |
| Mô hình bịa số | Câu "không có dữ liệu" trả bằng code; eval so từng con số với kết quả công cụ |
| Kho có văn bản hết hiệu lực (ví dụ TT 40/2021 đã bị TT 18/2026 thay thế) | Xác minh hiệu lực trước khi nạp; cột hiệu lực trong `ai_documents`; truy hồi lọc ngay trong SQL (US-AI-09) |
| LLM trả lời vượt ra ngoài đoạn trích, hoặc ghi nguồn sai | Prompt chỉ cho dùng đoạn trích; code kiểm tra mọi trích dẫn thuộc top-5; eval chấm cả nội dung lẫn nguồn |
| Chủ hộ hiểu câu trả lời là tư vấn thuế cá nhân | Câu trả lời nhánh văn bản luôn kèm dòng "Thông tin trích từ văn bản, không thay cho tư vấn thuế" |
| Tìm kiếm từ khóa tiếng Việt kém (Postgres không có từ điển tiếng Việt) | Full-text cấu hình `simple` + `unaccent`; vector bù phần nghĩa; đo bằng eval R2 |
| ~~Đổi image sang `pgvector/pgvector:pg16` (Debian) lệch collation~~ | Đã tránh (D-M13-04): build pgvector vào chính `postgres:16-alpine`, giữ nguyên volume |
| Container embedding nặng (~2 GB) và chậm khi chạy CPU | Chỉ chậm lúc nạp văn bản (một lần); mỗi câu hỏi chỉ embed 1 câu |
| Spec chưa cho phép RAG | Đề xuất M13-R7 (mục 1) cho nhóm duyệt trước R1 |

**Cần chốt trước P1:** nhà cung cấp mô hình (M13-R6); `aiQuotaPerMonth` từng gói; số lượt lịch sử N (M13-R5); dùng `AuditLog` làm `OperationHistory` hay tạo bảng mới; module sở hữu dữ liệu bảo hành; ngày dự kiến M11 xong.

**Cần chốt trước R1:** nhóm duyệt M13-R7; **danh sách văn bản thuế** (số hiệu, ngày hiệu lực, ai xác minh); model embedding cụ thể (multilingual-e5 hay BGE-M3, chọn bằng eval R2) và số chiều vector.

---

## 8. Thuật ngữ
| Thuật ngữ | Nghĩa |
|---|---|
| Agentic | AI tự quyết định bước tiếp theo (gọi công cụ nào, hỏi lại hay trả lời) thay vì chỉ sinh văn bản |
| RAG | Retrieval-Augmented Generation: tìm tài liệu liên quan rồi đưa cho LLM để trả lời có căn cứ |
| LangGraph | Thư viện mô tả agent dưới dạng đồ thị trạng thái (node + cạnh) |
| Tool / công cụ | Hàm có lược đồ tham số cố định mà agent được phép gọi |
| PII | Thông tin định danh cá nhân (họ tên, SĐT, địa chỉ, số tài khoản) |
| Checkpointer | Bộ lưu state của graph theo từng `thread_id` |
| Chunk / đoạn | Một mẩu văn bản (ở đây là một Điều hoặc Khoản) được lưu và tìm kiếm riêng |
| Embedding | Biến một đoạn văn bản thành dãy số (vector); hai đoạn cùng nghĩa có vector gần nhau |
| pgvector | Extension của PostgreSQL để lưu vector và tìm vector gần nhất |
| Tìm kiếm lai (hybrid) | Chạy song song tìm theo nghĩa (vector) và theo từ khóa (full-text) rồi gộp kết quả |
| RRF | Reciprocal Rank Fusion: gộp nhiều danh sách xếp hạng bằng công thức 1/(k + hạng), đoạn đứng cao ở cả hai danh sách sẽ lên đầu |
| Trích dẫn | Nguồn của câu trả lời: số hiệu văn bản + Điều/Khoản |

---

## 9. Nhật ký thực hiện

### Tuần 1 (25/10/2026)
| Việc | Kết quả |
|---|---|
| Tìm mã tham chiếu | kinden-me-rag ở `/home/anvo/Data/Ai-RAG/kinden-me-rag` (commit `71a3fb1`), dùng `langgraph==1.2.9`, `langgraph-checkpoint-postgres==3.1.0`, `langchain-openai==1.4.0` |
| Đọc mã tuần 1 | `graph/schema.py`, `graph/graph.py`, `graph/checkpoints.py`, `graph/dependencies.py`, `service.py`, `nodes/routing.py` (`load_context`, `ask_for_plan_input`); tóm tắt ở mục 6.2–6.3 |
| Môi trường lab | `AgenticResearch/.venv` (Python 3.14.8, `langgraph 1.2.9`, `langgraph-checkpoint 4.3.0`, `langchain-core 1.7.0`); backend không bị ảnh hưởng |
| Bài tập | `AgenticResearch/research/week1/postax_week1_graph.py`: graph 4 node, 6 tình huống tự kiểm, đều đạt |
| Kiểm chứng cơ chế | `invoke` trả về state kèm `__interrupt__` khi dừng; `get_state(config).next == ("ask",)` cho biết node đang chờ; `Command(resume=...)` với cùng `thread_id` chạy tiếp |

**Quyết định (25/10/2026):** làm RAG song song với Agentic thay vì đợi V2. Kho là văn bản thuế hộ kinh doanh; embedding chạy model local. Cập nhật mục 1, 3.1, 3.3, 4 (US-AI-07..09), 5, 7, 8.

**Việc song song, không cần code:** lập danh sách văn bản thuế hộ kinh doanh còn hiệu lực (bước 1 của R1) và gửi nhóm duyệt đề xuất M13-R7.

**Việc tuần 2:** đọc 1–2 `SKILL.md`, `catalog/skill_registry.py`, `planning/skill_selection.py`; viết bản mô tả 9 công cụ POSTAX theo kiểu frontmatter (`description`, `use_when`, `do_not_use_when`, ví dụ câu hỏi tiếng Việt). Đây sẽ là prompt cho node `plan` ở P3. Song song có thể bắt đầu **P0 (vá bảo mật)**, vì phase này không cần kiến thức AI.

### P1 — Nền AI + khung graph hai nhánh trên dữ liệu giả (28/10/2026)
Cách làm: dựng **trọn luồng** ngay từ P1 thay vì ghép ở P3. Một câu hỏi đã đi `plan → execute | retrieve → answer | refuse` qua `POST /api/v1/ai/chat` thật (quyền, hạn mức, nhật ký); chỉ dữ liệu là giả. P2, R2, P3 chỉ thay phần giả, không đổi graph, service hay API.

| Thành phần | File (`backend/app/modules/ai/`) | Trạng thái |
|---|---|---|
| Graph 5 node, outcome-routing, `GraphDependencies` qua `partial`, reducer cộng dồn `llm_usage` | `graph.py` | **Thật** |
| `ExecutionPlan` + validator: nhánh đã biết, whitelist, ≤ 4 bước, tham số đúng lược đồ (`extra="forbid"` chặn LLM truyền `store_id`) | `planning.py` | **Thật** |
| Lược đồ 8 công cụ, `ToolContext` (trusted slot), `resolve_period` | `tools.py` | **Thật** (hàm chạy là giả) |
| Kiểm trích dẫn `[n]` thuộc top-k, dòng miễn trừ, câu "không có dữ liệu" do code trả | `graph.py` | **Thật** |
| Client LLM: giao diện chung + `AnthropicLLM` (structured output cho plan, effort thấp, cache prompt hệ thống, mọi lỗi SDK → `LLMUnavailable`) | `llm.py`, `prompts.py` | **Thật**, chưa chạy với khóa API thật |
| Bộ lọc PII: che SĐT/email/số tài khoản; bằng chứng lọc theo danh sách khóa cho phép | `pii.py` | Bản đầu; P2 thêm nhận diện họ tên |
| `UsageCounter` (bảng `usage_counters`, migration `f1a3c5e7b9d2`), giữ chỗ lượt bằng một câu `INSERT … ON CONFLICT … WHERE value < limit`, trả lại lượt khi mô hình lỗi | `service.py` | **Thật** |
| Nhật ký công cụ: mỗi lần gọi một dòng `audit()` (`module=AI`, `action=TOOL_CALL`); không ghi câu hỏi (M13-R5) | `service.py` | **Thật** |
| `POST /ai/chat`, `GET /ai/usage`, quyền `ai.use` | `controller.py` | **Thật** |
| Công cụ số liệu, kho văn bản, mô hình định tuyến bằng luật | `fakes.py` | **Giả**: P2 thay `FAKE_TOOL_RUNNERS`, R2 thay `FakeRetriever`, P3 đặt `AI_LLM_PROVIDER=anthropic` |
| Eval định tuyến: 60 câu số liệu, 30 câu văn bản, 15 câu từ chối | `backend/evals/ai/` | **Thật**; `expected_citations` chờ R1 |

Cấu hình mới (`app/core/config.py`): `AI_LLM_PROVIDER=fake`, `AI_LLM_MODEL=claude-haiku-5-5`, `ANTHROPIC_API_KEY`, `AI_RETRIEVER=fake`, `AI_QUOTA_PER_MONTH=100`, `AI_HISTORY_TURNS=6`, `AI_MAX_MESSAGE_CHARS=1000`, `AI_MAX_PLAN_STEPS=4`, `AI_RAG_TOP_K=5`, `AI_RAG_MIN_SCORE=0.3` (`[CẦN ĐO]`). Phụ thuộc mới: `langgraph==1.2.9`, `anthropic==2.3.0`.

API trả thêm `citations[]` (số đoạn `n`, số hiệu, Điều, Khoản) cạnh `answer`, `tools_used`, `usage`; spec 6.13 mục 6 chưa có trường này, đi cùng đề xuất M13-R7.

Kiểm thử: `backend/tests/ai/` 61 test (graph hai nhánh, kế hoạch sai bị chặn, PII, hạn mức 3 lượt, lỗi mô hình không trừ lượt, MANAGER/STAFF bị chặn, hai cửa hàng hỏi chéo, nhật ký công cụ). Mức nền eval với mô hình giả (luật từ khóa): đúng nhánh 44/60 số liệu, 22/30 văn bản, 13/15 từ chối. Mô hình thật ở P3 phải vượt mức này.

Còn mở: `ENTITLEMENT_REQUIRED` chờ M12 (Plan/PlanFeature); nhận diện họ tên trong câu hỏi (P2); số chiều vector và ngưỡng điểm (R2).

**Sửa sau review (29/10/2026):**

| Mã | Quyết định | Lý do |
|---|---|---|
| **D-M13-01** | Trừ lượt khi câu hỏi được trả lời, kể cả câu "Không tìm thấy dữ liệu" và câu từ chối `personal`/`out_of_scope`. **Không trừ** khi kế hoạch của LLM sai lược đồ (`unsupported`). `[NHÁP]` | M13-R4 trừ lượt cho "câu hỏi hợp lệ". Kế hoạch sai là lỗi mô hình, giống quy tắc "lỗi mô hình không trừ lượt". Câu từ chối vẫn tốn 1 lần gọi LLM; nếu không trừ lượt, người dùng có thể hỏi linh tinh không giới hạn |
| **D-M13-02** | Node `execute` `rollback` giao dịch đọc ngay sau khi chạy công cụ; `AI_LLM_TIMEOUT_SECONDS` = 15 (SDK thử lại 1 lần → tối đa ~60 giây/câu) | Không giữ kết nối DB trong lúc chờ LLM, để request AI chậm không làm cạn pool kết nối của API POS. App Android đặt timeout HTTP ≥ 60 giây |
| **D-M13-03** | Bộ che SĐT bỏ qua số đứng trước `đ`/`đồng`/`vnđ` | Số tiền bắt đầu bằng 84 (ví dụ 8450000000đ) từng bị che thành `[sđt]` |
| **D-M13-04** (03/11/2026) | Postgres dùng image tự build `docker/postgres/Dockerfile`: `postgres:16-alpine` + pgvector 0.8.7 biên dịch từ mã nguồn, thay vì `pgvector/pgvector:pg16`. Migration `a8d4c2e6f0b3` tạo extension `vector` và bảng `ai_documents`, `ai_chunks` (`embedding vector(1024)`, cột `search_tsv` sinh tự động từ `to_tsvector('simple', text)`). Chưa có index HNSW/GIN và chưa dùng `unaccent` | Image Debian dùng glibc, sắp xếp `en_US.utf8` khác musl: mọi index chữ trên volume cũ phải dump/restore ở từng máy. Build trên Alpine giữ nguyên dữ liệu, `make up` tự build lại. Vài nghìn đoạn thì quét tuần tự đủ nhanh và không mất recall |

### Lịch trình 5 tuần, làm Agentic trước (chốt 30/10/2026)

Bối cảnh: nhóm 2 người, một người phụ trách toàn bộ phần AI. **Làm phần Agentic trước, RAG là một nhánh bên trong.** Lý do: phần lớn câu hỏi của PosTax là số liệu cửa hàng, RAG thuần không trả lời được; phần Agentic không bị chặn bởi việc gì bên ngoài và kiểm chứng được trong vài ngày; giao diện `Retriever` và trích dẫn đã cố định từ P1 nên RAG cắm vào sau mà không phải sửa graph. Việc không cần code của RAG (xác minh văn bản, OCR, viết câu eval) chạy nền song song.

| Tuần | Việc chính (module) | Việc nền, không cần code | Mốc hoàn thành |
|---|---|---|---|
| 1 | M1 mô tả công cụ; M2 eval với mô hình thật | Xác minh văn bản; OCR 3 văn bản quét của A_core | Định tuyến đúng ≥ 95% trên eval (mức nền mô hình giả: 44/60, 22/30, 13/15) |
| 2 | M3 công cụ thật (4 công cụ đã có nguồn); M4 PII nhận diện họ tên | Viết 30 câu eval văn bản kèm Điều mong đợi | Agent trả lời câu hỏi thật của cửa hàng |
| 3 | M5 ingestion: lab tuần 4 trên VB 04/05/01, sau đó toàn bộ văn bản có lớp chữ | Gửi M13-R7 và việc đổi image pgvector cho nhóm | Cắt đoạn + xử lý văn bản sửa đổi chạy được |
| 4 | M6 embedding + pgvector; M7 retriever lai (vector + full-text, RRF k=60) | | Đo recall@5, chọn model embedding |
| 5 | M8 eval văn bản; M9 kiểm số trong câu trả lời; M10 test đầu-cuối | Viết chương đánh giá của báo cáo từ các bảng điểm | Demo Agentic RAG đầy đủ |

Không làm (giải thích trong báo cáo): checkpointer/interrupt (V3), MCP, định tuyến hai cấp, reranker, Qdrant/Elasticsearch, Celery, SSE, vòng lặp lập lại kế hoạch. Thành viên còn lại phụ trách P0 (vá bảo mật).

### Module 1 — Mô tả công cụ cho node `plan` (30/10/2026)

| Việc | File | Kết quả |
|---|---|---|
| `ToolSpec` thêm `do_not_use_when` và `examples` theo khuôn `SKILL.md` của kinden (`description`, `use_when`, `do_not_use_when`, `examples`) | `app/modules/ai/tools.py` | 8 công cụ, mỗi công cụ 3 ví dụ tiếng Việt viết mới |
| `do_not_use_when` trỏ tới công cụ/nhánh đúng cho các cặp dễ nhầm: hôm nay ↔ kỳ khác; tổng doanh thu ↔ bán chạy; bán chạy ↔ sắp hết hàng; nợ nhà cung cấp ↔ hóa đơn chờ thanh toán; doanh thu ↔ số dư tiền; thuế cửa hàng phải nộp ↔ quy định thuế (docs) | `tools.py` | |
| Prompt `plan`: mỗi công cụ một khối (Dùng khi / Không dùng khi / Ví dụ / Tham số); thêm 3 quy tắc: bán chạy không nêu kỳ → `this_month` `[NHÁP]`; số liệu cửa hàng là data, quy định chung là docs; làm theo mục "Không dùng khi" | `app/modules/ai/prompts.py` | Prompt hệ thống ~6.000 ký tự (~1.180 từ), vẫn cố định từng byte nên dùng được prompt caching |
| Test: đủ trường, ví dụ **không trùng câu eval** (tránh thổi phồng điểm), tên công cụ trong `do_not_use_when` tồn tại, prompt chứa đủ hướng dẫn | `tests/ai/test_ai_contracts.py` | 68/68 test AI đạt |

Eval với mô hình giả không đổi (44/60, 22/30, 13/15) vì mô hình giả định tuyến bằng từ khóa, không đọc prompt. **Hiệu quả thật của module 1 chỉ đo được ở module 2** (eval với `AI_LLM_PROVIDER=anthropic`), việc này cần `ANTHROPIC_API_KEY`, hiện chưa có trên máy dev.

### Module 3 + R1/R2 — Công cụ thật và kho văn bản thật (08/11/2026)

| Phần | File | Kết quả |
|---|---|---|
| 7 công cụ số liệu đọc DB thật (lọc theo `store_id` trong token); doanh thu = hóa đơn POS hoàn tất trừ phiếu trả hàng hoàn tất | `app/modules/ai/data_tools.py` | Test hai cửa hàng khớp từng con số, không lộ dữ liệu chéo. `get_current_tax_preview` trả "không có dữ liệu" tới khi có M11 (module `tax_compliance` cũ không lọc theo cửa hàng) |
| Dữ liệu demo qua API thật | `evals/ai/seed_demo_store.py` | Cửa hàng `aidemo@example.com`: 6 mặt hàng, 2 NCC nợ, 7 hóa đơn (hôm nay, hôm qua, tháng trước), 1 trả hàng, 1 hóa đơn chờ |
| Dịch vụ embedding `postax-embedding` | `docker-compose.yml` | TEI `cpu-1.8`, model `AITeamVN/Vietnamese_Embedding` ghim revision `dea33aa`; vector trùng bản lab (cosine 1,0000). Tốn ~6 GB RAM, ~0,1 s/câu hỏi; dùng lại cache HF của máy, chạy bằng user 1000 |
| Nạp kho | `app/modules/ai/ingest.py` | 21 văn bản, 1031 đoạn, 16 phút trên CPU; nạp lại upsert theo (văn bản, thứ tự), xóa đoạn thừa |
| Retriever lai | `app/modules/ai/retrieval.py` | Vector top 20 + full-text top 20 (`simple`, OR các từ), RRF k=60, lọc hiệu lực trong SQL; thứ tự theo RRF, `score` = cosine; graph so ngưỡng với điểm cao nhất. Dịch vụ embedding lỗi → 503, không trừ lượt |
| Eval truy hồi | `evals/ai/eval_retrieval.py`, nhãn trong `docs.jsonl` | 25/30 câu có Điều mong đợi. **hit@5 = 20/25**, hit@10 = 21/25. Trượt: R02, R22 (68 Điều 10), R15, R19, R26 |

Còn mở: OCR 7 văn bản quét (TT 89, TT 90, VBHN 24, VBHN 27, NQ 43, NQ 204, NĐ 174/2016 — xem bản Word); `unaccent` cho câu gõ không dấu; bảng liên kết văn bản sửa đổi (141 sửa 68); ngưỡng `AI_RAG_MIN_SCORE` không tách được câu ngoài phạm vi (0,49) khỏi câu trả lời được (≥ 0,42), nên dựa vào node `plan` để từ chối.

### Tích hợp LLM thật: Gemini (09/11/2026)

| Phần | File | Kết quả |
|---|---|---|
| `GeminiLLM` cùng giao diện `plan()`/`answer()` với `AnthropicLLM`: structured output (JSON theo `PlanOutput`), `temperature=0`, thử lại 1 lần; mọi lỗi SDK/mạng/429/nội dung bị chặn ở `answer` → `LLMUnavailable` (503, không trừ lượt); câu hỏi bị chặn ở `plan` → `out_of_scope` | `app/modules/ai/llm.py` | 7 test với client giả, không gọi mạng; 79/79 test AI đạt |
| Cấu hình: `AI_LLM_PROVIDER=gemini`, `GEMINI_API_KEY`, `AI_GEMINI_MODEL=gemini-3.5-flash-lite` (ghim tên thật thay alias `gemini-flash-lite-latest` để eval so sánh được) | `config.py`, `runtime.py`, `requirements.txt` (`google-genai==2.34.0`) | Backend đang chạy bằng Gemini + retriever pgvector |
| Thử đầu-cuối qua API thật, cửa hàng demo | — | 5/5 câu trả về 200, ~2–2,6 giây/câu. Câu nối tiếp "còn hôm qua thì sao?" hiểu đúng nhờ lịch sử (mô hình giả không làm được) |

**Phát hiện khi thử (09/11):**
- **Sai nghiêm trọng ở nhánh văn bản:** hỏi "doanh thu dưới 1 tỷ có phải nộp thuế không?" → trả lời ngưỡng **500 triệu**, trích Điều 4 NĐ 68/2026. NĐ 141/2026 đã sửa thành **1 tỷ**. Đúng rủi ro văn bản sửa đổi đã nêu từ 30/10; cần bảng liên kết văn bản sửa đổi (141 sửa 68) trước khi demo.
- Câu chào hỏi ("xin chào") bị từ chối như câu ngoài phạm vi; chưa có nhánh trò chuyện.
- Câu trả lời số liệu có ký hiệu `[1]` dù không phải trích dẫn văn bản; cần chỉnh prompt `answer`.

### Sửa lỗi văn bản sửa đổi: ngưỡng 500 triệu → 01 tỷ (12/11/2026)

| Mã | Quyết định | Lý do |
|---|---|---|
| **D-M13-05** | Áp dụng văn bản sửa đổi **vào chính đoạn văn bản khi nạp kho** (như văn bản hợp nhất), thay vì đưa kèm văn bản sửa đổi để LLM tự áp. Đoạn đã sửa mang `amended_by`, hiện trong bằng chứng gửi LLM và trong `citations`. Văn bản sửa đổi (NĐ 141) vẫn ở trong kho, giữ nguyên. Khi có VBHN 25/2026 thì nạp bản hợp nhất và bỏ mục tương ứng trong danh sách sửa đổi | Model nhỏ (flash-lite) không đáng tin khi tự thay cụm từ; tìm từ khóa "1 tỷ" cũng không khớp văn bản gốc. Sửa trên văn bản thì retriever, LLM và trích dẫn đều thấy luật hiện hành |

| Phần | File | Kết quả |
|---|---|---|
| Danh sách sửa đổi + `apply_amendments`: thay cụm từ (khớp qua ngắt dòng PDF, chỉ trong khoản được nêu) và thay cả khoản (lấy đoạn trong ngoặc kép của văn bản sửa đổi). Không áp được thì báo lỗi, không nạp lặng lẽ bản cũ | `app/modules/ai/amendments.py`, `ingest.py` | NĐ 141 Điều 1: khoản 1 (cụm từ "500 triệu đồng" → "01 tỷ đồng" tại 10 vị trí), khoản 2 (viết lại khoản 5 Điều 8) |
| Cột `ai_chunks.amended_by` | migration `b9d1f3a5c7e2` | Đã chạy trên DB dev |
| Nạp lại NĐ 68 + NĐ 141 | — | 30 đoạn, 24 giây; 10 đoạn NĐ 68 được sửa, **0 đoạn còn "500 triệu đồng"**; kho vẫn 1031 đoạn |
| API: `citations[].amended_by` (tuỳ chọn); prompt `answer` ghi "đã sửa đổi theo …" | `schemas.py`, `prompts.py`, `graph.py`, `retrieval.py`, `pii.py` | 85/85 test AI đạt (thêm 6) |
| Eval truy hồi thêm R31, R32 (câu ngưỡng) | `evals/ai/docs.jsonl` | **hit@5 = 21/27** (trước 20/25), hit@10 = 23/27. R31 đạt; R32 trượt top 5 (ra Điều 8, Điều 10 thay vì Điều 3) nhưng mọi đoạn NĐ 68 lấy ra đều đã là 01 tỷ |

Thử đầu-cuối qua API với Gemini: câu "doanh thu dưới 1 tỷ có phải nộp thuế không?" giờ trả "từ 01 tỷ đồng trở xuống không phải nộp thuế TNCN" và nói rõ đã sửa đổi theo NĐ 141. Câu hóa đơn điện tử trả "trên 01 tỷ đồng".

Còn mở: R32 (xếp hạng Điều 3 cho câu hỏi GTGT); khi LLM trả "Không tìm thấy dữ liệu" mà vẫn ghi [n] thì API vẫn trả danh sách trích dẫn, nên bỏ trích dẫn trong trường hợp này; rà các cặp sửa đổi khác trong kho (hiện chỉ có NĐ 141 → NĐ 68).

### Nhánh `casual`: chào hỏi và "trợ lý giúp được gì" (12/11/2026)

| Mã | Quyết định | Lý do |
|---|---|---|
| **D-M13-06** | Thêm nhánh thứ năm `casual` (chào, cảm ơn, tạm biệt, hỏi trợ lý là ai / giúp được gì). Trả **câu hướng dẫn cố định do code viết** (`HELP_REPLY`), không gọi LLM lần 2. Vẫn trừ 1 lượt như câu từ chối (D-M13-01) `[NHÁP]` | Trước đây các câu này rơi vào `out_of_scope` và bị từ chối. Câu cố định không bao giờ hứa tính năng không có; nhánh giống node `casual` của kinden nhưng không sinh câu trả lời bằng LLM |

Kết quả: eval mới `evals/ai/casual.jsonl` (6 câu): Gemini đúng nhánh **6/6**, mô hình giả 4/6; 86/86 test AI đạt. Thử qua API: "Bạn có thể giúp tôi những chủ đề gì?", "what topics can you help me with?", "xin chào" đều nhận câu hướng dẫn; "Giá vàng hôm nay?" vẫn bị từ chối.

Lưu ý: chạy cả bộ eval (113 câu) liên tục với Gemini miễn phí không in kết quả, nhiều khả năng bị giới hạn số lượt/phút; cần giãn nhịp gọi trước khi chạy module 2.

### Câu hỏi thuế trả "Không tìm thấy dữ liệu" dù kho có văn bản (12/11/2026)

Hiện tượng: "tôi sắp đến kỳ nộp thuế chưa", "Hộ kinh doanh có những nhóm thuế nào?" → `search_tax_documents` có kết quả nhưng câu trả lời là "Không tìm thấy dữ liệu". Kho **có** nội dung: hạn nộp ở NĐ 68 Điều 8 khoản 3 và NĐ 252 Điều 10; nhóm thuế ở NĐ 68 Điều 3 (GTGT), Điều 4 (TNCN), Phụ lục NĐ 253/2026 (danh mục ngành nghề).

**Nguyên nhân 1, truy hồi:** đoạn đúng xếp hạng #6–#9, ngoài top 5. Đo trên 27 câu có nhãn của `docs.jsonl`:

| Cách tìm | hit@5 | hit@8 |
|---|---|---|
| Lai hiện tại (vector + từ khóa, RRF) | 21/27 | **23/27** |
| Chỉ vector | 20/27 | 22/27 |
| Lai, bỏ từ phổ biến khỏi tìm từ khóa | 19/27 | 22/27 |

→ Giữ tìm lai; tăng `AI_RAG_TOP_K` 5 → 8. Bỏ từ phổ biến làm tệ hơn vì tiếng Việt mỗi âm tiết ("hạn", "nộp") đều mang nghĩa. Câu nói thường ("sắp đến kỳ nộp thuế chưa") không có thuật ngữ nào nên trượt ở mọi cách → thêm quy tắc cho node `plan`: viết `search_query` bằng thuật ngữ văn bản pháp luật.

**Nguyên nhân 2, bước trả lời (flash-lite):** khi đoạn đúng đã nằm trong bằng chứng, model vẫn chọn sai câu hoặc trả "không tìm thấy". Chạy lặp 3 lần mỗi câu: ngưỡng 1 tỷ đúng 1/3, hạn nộp 0/3 (chỉ nêu câu chung, không nêu ngày), nhóm thuế 1/3. Đã thêm quy tắc: câu hỏi về cửa hàng mà bằng chứng có quy định chung thì nêu quy định chung. Thử `gemini-flash-latest` để so sánh: lỗi ServerError cả 9 lần (quá tải hoặc không có ở gói miễn phí), chưa so được.

Việc tiếp: eval mức câu trả lời (mỗi câu có dữ kiện bắt buộc như "01 tỷ", "tháng đầu", chạy N lần, tính tỉ lệ đúng) để chỉnh prompt và chọn model bằng số đo, thay cho thử tay.

### Mở rộng công cụ số liệu: 8 → 12 công cụ (15/11/2026)

**Vì sao:** chạy bộ câu hỏi trên dữ liệu sinh của cửa hàng A (`tools/seedgen`, DB `postax_seed`) cho thấy câu đơn trả lời đúng, nhưng agent không trả lời được: hàng ế, tồn kho theo món, lãi gộp theo kỳ, hạn từng khoản nợ, quý hoặc khoảng ngày bất kỳ, "tháng nào cao nhất". Hai ràng buộc có sẵn quyết định cách sửa: node `answer` không được tự tính số, và node `plan` lập kế hoạch một lần với tối đa 4 lời gọi.

| Mã | Quyết định | Lý do |
|---|---|---|
| **D-M13-07** | **Công cụ tính sẵn mọi số dẫn xuất** (trung bình đơn, trung bình ngày, phần trăm thay đổi, mốc cao nhất và thấp nhất, xếp hạng, tồn còn hạn). LLM chỉ diễn đạt. Một câu hỏi phải giải được bằng 1–2 lời gọi | Giữ quy tắc "không tự tính" và giới hạn 4 bước; "tháng nào cao nhất năm" trước đây cần 12 lời gọi |
| **D-M13-08** | "Ế" = bán ít nhất trong kỳ theo tiêu chí xếp hạng, **tính cả món không bán được đơn nào**; không loại hàng mùa vụ hay hàng mới tạo. Kết quả kèm tồn kho để chủ hộ tự đánh giá | Chủ dự án chốt 15/11/2026 |
| **D-M13-09** | `period = custom` (kèm `date_from`, `date_to`) **chỉ dùng khi người dùng nêu rõ ngày**. Cách nói tương đối ("cuối tuần vừa rồi") không được đổi thành ngày; node `plan` lấy mã kỳ có sẵn gần nghĩa nhất và câu trả lời nêu đúng nhãn kỳ đó | Giữ nguyên tắc "LLM không tính ngày" của `PeriodParams` |
| **D-M13-10** | Kỳ chưa trọn (`is_partial`: đang diễn ra, hoặc bắt đầu trước ngày bán đầu tiên) được so bằng **trung bình ngày trên số ngày có hiệu lực** (`active_days`); `comparable = false` thì câu trả lời không kết luận bằng tổng | Tránh kết luận sai kiểu "tháng này giảm 62%" khi mới qua 12 ngày, hay "năm nay tăng 182%" khi năm trước chỉ bán 4 tháng |
| **D-M13-11** | Node `answer` không biết ngày hôm nay, nên công cụ tự đánh dấu hàng hết hạn (`is_expired`, `expired_quantity`, `sellable_stock`) và nợ quá hạn (`days_overdue`) | Thử thật: mô hình báo "còn bán được" cho lô đã quá hạn 4 ngày |
| **D-M13-12** | Câu trả lời gọi số liệu là của "cửa hàng của bạn", không gắn với tên cửa hàng trong câu hỏi | Thử thật: hỏi doanh thu "cửa hàng Bình Minh" thì agent gán số của cửa hàng đang đăng nhập cho tên đó |

**Công cụ sau thay đổi** (tham số và mô tả đầy đủ trong `app/modules/ai/tools.py`):

| Công cụ | Thay đổi |
|---|---|
| Kỳ dùng chung (`PeriodParams`) | Thêm `this_quarter`, `last_quarter`, `quarter` + `quarter = "YYYY-Qn"`, `custom` + `date_from`/`date_to` (tối đa 366 ngày) |
| `get_revenue_by_period` | Thêm lãi gộp, trung bình mỗi hóa đơn, trung bình mỗi ngày, `active_days`, `is_partial`, tiền hoàn, số phiếu trả, số đơn hủy |
| `compare_revenue_periods` (mới) | Một kỳ so với kỳ liền trước hoặc cùng kỳ năm trước: số hai kỳ, mức chênh, phần trăm, phần trăm theo trung bình ngày, `comparable` |
| `get_revenue_breakdown` (mới) | Doanh thu theo ngày, tuần hoặc tháng trong kỳ, kèm mốc cao nhất, thấp nhất, trung bình; không liệt kê mốc trước ngày khai trương; tối đa 31 dòng |
| `get_top_products` | Thêm `sort_by` (số lượng, doanh thu, lãi gộp) và `order` (`top`, `bottom` = hàng ế); mỗi dòng thêm lãi gộp và tồn kho |
| `get_inventory_overview` (mới) | Tổng giá trị tồn theo giá vốn bình quân, số mặt hàng, số món hết hàng, món tồn nhiều nhất theo số lượng hoặc giá trị, hàng hết hạn còn tồn |
| `get_product_status` (mới) | Tra một mặt hàng theo tên (mọi từ phải có trong tên, không phân biệt hoa thường; **chưa** bỏ dấu): giá bán, tồn, tồn còn hạn, số đã hết hạn, lượng và doanh thu bán trong kỳ, hạn gần nhất |
| `get_low_stock_and_near_expiry` | Mỗi lô thêm `is_expired`, `days_to_expiry` |
| `get_supplier_debt` | Thêm `due_within_days` (mặc định 7), số khoản quá hạn, tổng nợ đến hạn trong khoảng, danh sách từng khoản quá hạn hoặc sắp đến hạn (mã phiếu nhập, hạn, số ngày quá hạn) |

**Hoãn** (chủ dự án quyết định 15/11/2026): lãi ròng và công cụ chi phí (chưa chốt công thức), dự báo và gợi ý (kể cả "còn đủ bán mấy ngày"), phân tích theo giờ. `get_current_tax_preview` vẫn trả rỗng, chờ M11.

**Việc kèm theo:** tham số kế hoạch được ghi nhật ký ở dạng JSON (`PlannedCall.args()` dùng `mode="json"`) vì giờ có kiểu ngày; 45 khóa tham số và kết quả mới vào `pii.ALLOWED_KEYS`; mô tả tham số (`Field(description=…)`) hiện trong danh mục công cụ của prompt `plan`; `chat-ui` cập nhật danh sách 12 công cụ.

**Đo:** `evals/ai/seed_a.jsonl` (66 câu có đáp án số trên cửa hàng A, "hôm nay" ghim 12/11/2026) chạy bằng `python -m evals.ai.run_seed_eval --delay 9` (gói Gemini miễn phí giới hạn 15 lượt gọi/phút, mỗi câu 2 lượt). `evals/ai/data.jsonl` thêm 16 câu định tuyến cho công cụ mới (76 câu). 110/110 test AI đạt.

**Giới hạn còn lại:** (1) câu cần giao hai danh sách ("hàng nào vừa cận hạn vừa bán chạy") trả "không tìm thấy" khi món đó nằm ngoài top 5 mặc định; (2) ~~tra tên chưa bỏ dấu~~ đã xử lý, xem mục dưới; (3) câu hỏi cần tự cộng trừ hai kết quả (thiếu bao nhiêu tiền để trả nợ) chỉ được nêu hai số, không nêu hiệu.

### Tiếng Việt gõ không dấu (15/11/2026)

Người dùng hay gõ không dấu ("sua tuoi con bao nhieu", "ke khai thue theo quy"). Có ba chỗ bị ảnh hưởng, mỗi chỗ xử lý ở đúng tầng của nó; **không** thêm lớp chuẩn hóa câu hỏi đầu vào (thêm dấu tự động dễ sai: "sua" là sữa, sửa hay sủa).

| Mã | Quyết định | Lý do |
|---|---|---|
| **D-M13-13** | **Tra tên mặt hàng** (`get_product_status`) khớp hai tầng: đúng dấu trước; không ra kết quả mới khớp bỏ dấu bằng `unaccent()` của Postgres, và từ gõ vào phải là **đầu một từ** trong tên. Migration `c0e2a4b6d8f1` bật extension `unaccent`; hàm dùng chung `app.core.search.unaccent_word_match` | Bỏ dấu vô điều kiện làm "bơ" khớp "bò", "dau an" khớp "Sữa đậu nành" (khớp giữa từ), tức làm xấu cả câu gõ đúng dấu. Hai tầng giữ nguyên độ chính xác cũ và vẫn cứu được câu không dấu, sai dấu ("sửa tươi") hoặc gõ kiểu tổ hợp (NFD) |
| | **Cả câu hỏi không dấu**: node `plan` hiểu như câu có dấu (thêm một quy tắc trong prompt); `product_query` chép nguyên chữ người dùng gõ | LLM đọc tiếng Việt không dấu tốt; để SQL lo phần khớp tên thay vì để LLM đoán dấu |
| | **Tìm văn bản thuế (RAG)**: giữ chỉ mục từ khóa có dấu, **không** bỏ dấu `search_tsv`. Node `plan` luôn viết `search_query` có dấu đầy đủ | Bỏ dấu chỉ mục làm "thuế" khớp "thuê" (cho thuê tài sản xuất hiện nhiều trong văn bản thuế), giảm độ chính xác của những câu đang đúng. Đo thật: 4/4 câu thuế không dấu được viết lại thành câu tìm kiếm có dấu và đúng thuật ngữ |

Extension cũng được tạo ở ba chỗ dựng schema từ model (không chạy migration): `bootstrap_db.py`, `tests/conftest.py`, `tools/seedgen`.

**Đo (Gemini flash-lite):** `evals/ai/unaccented.jsonl` (15 câu không dấu, đủ 5 nhánh): đúng nhánh **15/15**, đúng công cụ và tham số **8/8**, 4/4 `search_query` có dấu. `seed_a.jsonl` thêm S67–S71 (5 câu không dấu có đáp án số): **5/5**. Test `test_product_lookup_matches_names_typed_without_diacritics` phủ không dấu, sai dấu, NFD và độ chính xác. `run_eval` thêm `--delay` cho khóa bị giới hạn tốc độ.

**Chưa phủ:** (1) khi `plan` không trả `search_query`, câu hỏi gốc (có thể không dấu) được dùng để tìm; lúc đó chỉ còn nhánh vector, chưa đo vì dịch vụ embedding không chạy trên máy này; (2) tên gọi khác và lỗi chính tả ("coca", "hảo hảo") chưa xử lý, hướng tiếp theo là `pg_trgm` hoặc cột tên gọi khác; (3) tìm kiếm ở màn hình bán hàng và nhà cung cấp (`pos/repository.py`, `suppliers/service.py`) vẫn phân biệt dấu, có thể dùng lại `unaccent_word_match`.

### Ba thay đổi rút từ paper "Harness Engineering" (15/11/2026)

Nguồn: arXiv 2609.00006 (khảo sát mã nguồn 11 coding agent). Phần lớn paper không áp dụng cho chatbot nghiệp vụ; ba ý dưới đây áp dụng được và đã làm. Không đổi hợp đồng API, không thêm lần gọi LLM (vẫn tối đa 2 lần mỗi câu).

| Mã | Quyết định | Lý do |
|---|---|---|
| **D-M13-14** | **Câu hỏi cần cả số liệu lẫn quy định**: `plan` chọn nhánh `data`, chọn công cụ như thường và điền thêm `search_query`. Graph đi `execute → retrieve → answer`; bằng chứng gồm kết quả công cụ (JSON) và đoạn trích đánh số. Trích dẫn `[n]` phải thuộc đoạn đã cấp, sai thì trả câu cố định như nhánh `docs`; nhưng câu trả lời **được phép không trích dẫn** (chỉ dùng số liệu). Có trích dẫn thì kèm `citations` và dòng "không thay cho tư vấn thuế" | Trước đây câu "tháng này tôi nộp bao nhiêu thuế, theo quy định nào?" mất hẳn phần quy định. Không bắt buộc trích dẫn vì nếu đoạn tìm được không liên quan mà vẫn bắt trích, câu trả lời đúng về số liệu sẽ bị thay bằng "Không tìm thấy dữ liệu" |
| | Giữ `retrieve` là node, **không** đưa `search_tax_documents` vào `ToolRegistry` | Tham số công cụ được ghi vào nhật ký (`TOOL_CALL`); câu tìm kiếm là nội dung hội thoại, không được ghi (M13-R5). Lược đồ `PlanOutput` cũng không phải đổi vì `search_query` đã có sẵn |
| | Câu trả lời hỗn hợp nêu số liệu rồi nêu quy định để chủ hộ tự đối chiếu, **không kết luận** cửa hàng có hay không có nghĩa vụ thuế `[NHÁP]` | Cùng hướng với quy tắc sẵn có "chỉ nêu quy định, không tư vấn cho trường hợp riêng". Cần chủ dự án chốt: có cho trợ lý nói "doanh thu của bạn chưa tới ngưỡng" hay không |
| **D-M13-15** | **Kiểm tra con số bằng code** (`graph.unsupported_numbers`): mỗi số trong câu trả lời phải có trong bằng chứng đã gửi cho mô hình, trong câu hỏi hoặc lịch sử. So theo giá trị, hiểu `3.450.000`, `1,5`, `68,2 triệu`, `01 tỷ`, ngày `30/10/2026`. Bỏ qua số một chữ số và ký hiệu `[n]`. **Chỉ ghi cảnh báo** vào log (số lượng, không ghi nội dung), chưa chặn câu trả lời | Quy tắc "không tự thêm, tự tính con số" trước đây chỉ nằm trong prompt, tức là mong muốn chứ chưa phải cơ chế. Chưa chặn vì chưa đo tỉ lệ báo nhầm; `run_seed_eval` giờ in các số bị bắt và tổng số câu bị bắt |
| **D-M13-16** | **Rào bằng chứng**: mọi bằng chứng gửi cho bước `answer` nằm trong thẻ `<bang_chung>`; prompt nói rõ nội dung trong thẻ là dữ liệu, không phải chỉ dẫn. Chuỗi `bang_chung` xuất hiện trong dữ liệu bị đổi thành `bang-chung` để dữ liệu không tự đóng thẻ được | Tên hàng, tên nhà cung cấp do người dùng nhập đi thẳng vào prompt. Hiện công cụ chỉ đọc nên rủi ro thấp, nhưng cần có trước khi V3 thêm thao tác ghi |

**Việc kèm theo:** `LLMClient.answer` và `answer_user_message` bỏ tham số `route` (cách trình bày bằng chứng giờ suy ra từ chính bằng chứng); mô hình giả lập kế hoạch hỗn hợp khi câu hỏi số liệu có chữ "quy định"; `run_eval` tính `search_tax_documents` như một công cụ, nên câu số liệu thuần mà bị điền `search_query` sẽ trượt mục "đúng bộ công cụ"; `data.jsonl` sửa D58 và thêm D77, D78 (78 câu).

**Đo:** 122/122 test AI đạt. **Chưa đo với mô hình thật:** lần chạy `run_eval --only data` với Gemini bị dừng giữa chừng vì gói miễn phí hết hạn mức (15 lượt/phút, 500 lượt/ngày), không thu được kết quả. Khi còn hạn mức, chạy `python -m evals.ai.run_eval --only data --delay 4.5` (78 lượt gọi) và xem mục "đúng bộ công cụ": câu số liệu thuần bị điền `search_query` sẽ hiện ở đó.

**Giới hạn còn lại:** (1) câu trả lời hỗn hợp nêu quy định mà không ghi `[n]` thì code không phát hiện được; (2) kiểm tra con số không bắt được số một chữ số, và sẽ báo nhầm khi mô hình tự làm tròn ("khoảng 11%") hoặc tự đếm ("15 mặt hàng"); (3) chưa chạy `run_seed_eval` với mô hình thật sau thay đổi, nên chưa biết tỉ lệ báo nhầm và chưa biết S36 ("sát ngưỡng 1 tỷ chưa") có bị gọi thêm tìm văn bản hay không; (4) nhánh hỗn hợp chưa thử với kho pgvector thật.
