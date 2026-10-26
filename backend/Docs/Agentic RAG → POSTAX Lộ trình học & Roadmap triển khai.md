# Agentic RAG → POSTAX: Lộ trình học & Roadmap triển khai

Oct 22, 2026 · @An Võ

## Tổng quan kiến trúc

kinden-me-rag là một service Python (FastAPI) đứng giữa web portal và backend nghiệp vụ Kinden. Agent LangGraph đọc/ghi dữ liệu nghiệp vụ qua MCP tool, và trả lời câu hỏi tài liệu bằng RAG lai Qdrant + Elasticsearch. LLM và embedding chạy local qua API tương thích OpenAI.

&#91;embedded content: kiến trúc kinden-me-rag · API, agent, worker, lưu trữ\]

Agent không truy cập thẳng DB nghiệp vụ: mọi thao tác nghiệp vụ đi qua MCP backend, còn Postgres riêng của service chỉ giữ chat, run, checkpoint và metadata tài liệu.

| Tầng | Công nghệ |
| --- | --- |
| API | FastAPI, SSE, Pydantic v2 |
| Agent | LangGraph 1.2.9, langchain-openai 1.4, `AsyncPostgresSaver` |
| LLM | gemma4 qua llama.cpp, context 81.920 token |
| Embedding | multilingual-e5; đếm token chunk bằng tokenizer BGE-M3 |
| Lưu trữ | PostgreSQL 16 + Alembic, Qdrant 1.11, Elasticsearch 8.14 |
| Xử lý nền | Celery + Redis (queue `index_quality`, `maintenance`), Celery beat |
| Quan sát | Langfuse (tuỳ chọn, tắt mặc định) |

## Khái niệm cốt lõi

Cả agent là một **LangGraph StateGraph** gồm 16 node; mỗi node là một hàm async nhận state, trả về một phần state mới kèm `outcome`, và cạnh có điều kiện đọc `outcome` để chọn node kế tiếp. Nắm 8 khái niệm dưới đây là đọc được toàn bộ `src/features/agents/`.

| Khái niệm | Ý nghĩa | Nằm ở đâu |
| --- | --- | --- |
| State (`AgentGraphState`) | TypedDict chung cho mọi node: request, skill đã chọn, plan, slots, evidence, step\_index, mcp\_call\_count, outcome… | `graph/schema.py` |
| Outcome-routing | Node không gọi node khác; nó ghi `outcome` ("execute", "ask", "confirm", "replan"…), graph tự rẽ nhánh | `graph/graph.py` |
| GraphDependencies | Gói LLM, MCP client, DB, Qdrant, embedder; tiêm vào node bằng `functools.partial` nên node không giữ trạng thái | `graph/dependencies.py` |
| Skill (`SKILL.md`) | Một file Markdown/nghiệp vụ: frontmatter (`name`, `description`, `use_when`, `do_not_use_when`, `examples`) để định tuyến, thân bài là quy tắc + whitelist tool | `agents/skills/<group>/SKILL.md` |
| Progressive disclosure | Khởi động chỉ nạp frontmatter; chỉ đọc thân bài của skill được chọn → prompt nhỏ, LLM local vẫn chạy được | `catalog/skill_registry.py` |
| Two-level routing | Bước 1 chọn domain (5 domain + 4 route đặc biệt), bước 2 chọn skill trong domain: prompt giảm từ \~4.500 xuống \~1.200 + \~600 token | `planning/skill_selection.py` |
| ExecutionPlan | JSON plan do LLM sinh, được Pydantic + validator kiểm tra: tối đa 10 lời gọi MCP, chỉ tool trong whitelist, placeholder `{save_as.field}` nối kết quả bước trước | `planning/execution_plan.py` |
| Interrupt + Checkpointer | `interrupt()` dừng graph để hỏi người dùng; state lưu ở Postgres (`AsyncPostgresSaver`); lượt sau gửi `Command(resume=…)` để chạy tiếp | `graph/checkpoints.py`, `service.py` |

Ba quy tắc an toàn lặp lại khắp code, và nên mang nguyên sang POSTAX:

- **Ask-and-stop**: thiếu dữ liệu, `not_found` hoặc `ambiguous` thì hỏi lại rồi dừng, không đoán.
- **Không fallback chéo**: MCP lỗi hoặc yêu cầu không hỗ trợ thì không tự rơi sang RAG.
- **Mutation phải xác nhận**: tool có tiền tố `create_`, `update_`, `delete_`… luôn qua `confirm_plan` trước khi chạy.

### 16 node của graph

| Node | Việc nó làm | Outcome → node kế |
| --- | --- | --- |
| `load_context` | Đưa `project_id`, `user_id`, `vendor_id` tin cậy từ request vào `slots`, khởi tạo bộ đếm | → `select_skill` |
| `select_skill` | Song song: phân loại phụ thuộc ngữ cảnh + định tuyến 2 cấp; chốt ngôn ngữ trả lời (vi/en/ja) | selected → `plan_skill`; casual; rag → `prepare_rag`; document\_inventory; unsupported |
| `plan_skill` | Nạp thân SKILL.md, LLM sinh `ExecutionPlan`, validate; sai thì gửi feedback và thử lại | execute; ask → `ask_plan`; unsupported; stop |
| `ask_plan` | `interrupt` hỏi thông tin còn thiếu, ghép câu trả lời vào request | → `plan_skill` |
| `execute_step` | Chạy từng bước plan qua MCP, điền placeholder, cache `resolve_reference`, xử lý `for_each` (≤ 50 phần tử) | next/retry → chính nó; confirm; replan; clarify; answer; stop |
| `confirm_plan` | `interrupt` hỏi xác nhận mutation; LLM phân loại câu trả lời thành approve/reject/unclear | execute; ask\_again; stop |
| `clarify_resolution` | `interrupt` khi tham chiếu mơ hồ; tự nhận nếu chỉ khác hoa/thường, dấu, khoảng trắng | → `execute_step` |
| `generate_answer` | Stream câu trả lời từ evidence đã làm sạch (không lộ ID, tên tool) | → END |
| `prepare_rag` | Lập đúng 1 kế hoạch tìm kiếm, xác định phạm vi tài liệu | execute; ask → `ask_rag`; stop → `stop_rag`; failed |
| `execute_rag` | Tìm kiếm lai, gộp xếp hạng, stream câu trả lời có căn cứ, lưu bộ nhớ RAG rút gọn | completed; ask; stop; failed |
| `ask_rag` / `stop_rag` | Hỏi lại tài liệu nào, hoặc dừng kèm hướng dẫn | → `prepare_rag` / END |
| `document_inventory` | Đếm/liệt kê tài liệu đã index bằng SQL, không cần LLM sinh câu trả lời | → END |
| `casual` / `unsupported` / `stopped` | Chit-chat; từ chối lịch sự; kết thúc khi lỗi, hết ngân sách hoặc bị huỷ | → END |

### Các thành phần ngoài graph

- **API + SSE** (`api/chat_routes.py`, `features/chat/service.py`): nhận `POST /chat`, ghép rolling summary + 7 lượt gần nhất, stream sự kiện `reason` → `answer` → `done`.
- **AgentService** (`features/agents/service.py`): tạo/khôi phục *run*, dựng graph, lọc sự kiện công khai, ghi trạng thái `waiting_user`/`completed`.
- **Resume routing** (`graph/resume_routing.py`): khi run đang chờ, LLM phân loại tin nhắn mới là "trả lời câu hỏi cũ" hay "yêu cầu mới".
- **MCP client** (`shared/integrations/mcp/client.py`): gọi tool nghiệp vụ của backend qua HTTP, token Keycloak lấy lười (chỉ khi cần gọi tool).
- **Ingestion** (`features/ingestion/`, Celery): parse (LiteParse, OCR, vLLM, spreadsheet) → chunk theo header/bảng, đếm token BGE-M3 → embed → Qdrant + Elasticsearch.
- **RAG** (`features/rag/`): planner → tìm vector (Qdrant) và BM25 (Elasticsearch) song song → Reciprocal Rank Fusion → nối chunk liền kề → trả lời có căn cứ → review.
- **Vận hành**: Langfuse tracing (tắt mặc định), janitor xoá run/checkpoint quá 30 ngày, Alembic migration.

## Luồng một request end-to-end

Một lượt chat có thể kết thúc theo hai cách: chạy tới END và trả `completed`, hoặc dừng ở một `interrupt()` và trả `waiting_user`. Tin nhắn kế tiếp của người dùng sẽ nối tiếp đúng chỗ đã dừng.

&#91;embedded content: luồng một lượt chat qua graph · 3 nhánh, 4 điểm interrupt\]

Ví dụ lần theo câu "Gắn Daikin Industries vào dự án JTEC Nghe An":

1. `chat_routes` nhận request; `ChatService` ghép ngữ cảnh hội thoại; `AgentService.run_stream` tạo run mới với `thread_id = run.id`.
2. `load_context` đưa `project_id`/`user_id` từ request vào `slots`.
3. `select_skill` chọn domain rồi skill `client`; chốt ngôn ngữ tiếng Việt.
4. `plan_skill` đọc thân `skills/client/SKILL.md` và sinh plan: resolve dự án → resolve khách hàng toàn cục → kiểm tra chưa gắn (`must_not_exist`) → `create_client`.
5. `execute_step` chạy 3 bước đọc; tới `create_client` (tiền tố `create_`) thì trả `outcome: confirm`.
6. `confirm_plan` gọi `interrupt()`; client nhận câu hỏi xác nhận và `done` với `status: waiting_user`.
7. Người dùng gõ "đồng ý"; `resume_routing` nhận ra đây là câu trả lời, gửi `Command(resume={"reply": "đồng ý"})`.
8. LLM phân loại câu trả lời là `approve` → `execute_step` chạy `create_client` → `generate_answer` stream kết quả → `done` với `completed`.

## Lộ trình học 5 tuần

Học theo thứ tự graph → skill → execution → RAG → vận hành, mỗi tuần khoảng 8–10 giờ. Cuối mỗi tuần, bạn phải trả lời được câu tự kiểm tra mà không mở code.

| Tuần | Chủ đề | Đọc (theo thứ tự) | Bài tập thực hành | Câu tự kiểm tra |
| --- | --- | --- | --- | --- |
| 1 | LangGraph căn bản | `graph/schema.py`, `graph/graph.py`, `features/agents/service.py`, `graph/checkpoints.py` | Viết graph đồ chơi 3 node (route → ask → answer) có conditional edge, `interrupt()` và `InMemorySaver`; resume bằng `Command(resume=…)` | Vì sao node trả `outcome` thay vì tự gọi node kế? `thread_id` dùng để làm gì? |
| 2 | Skill và định tuyến | 1–2 file `skills/*/SKILL.md`, `catalog/skill_registry.py`, `catalog/domain_groups.py`, `planning/skill_selection.py`, `dev_docs/two_level_routing_summary_report.md` | Viết một SKILL.md cho nghiệp vụ giả định; chạy `tests/test_agent_two_level_routing.py` và `scripts/benchmark_two_level_routing.py` | Khi nào thân SKILL.md được nạp? `use_when` khác `description` ở điểm nào? |
| 3 | Plan và thực thi | `planning/skill_planning.py`, `planning/execution_plan.py`, `nodes/execution.py`, `nodes/confirmation.py`, `nodes/clarification.py`, `shared/integrations/mcp/client.py` | Vẽ tay lại đường đi của câu "Gắn Daikin vào dự án X"; chạy `test_agent_mutation_confirmation.py`, `test_agent_for_each.py`, `test_agent_runtime_replanning.py` | Placeholder `{save_as.field}` được điền ở đâu? Điều gì xảy ra khi vượt 10 lời gọi MCP? |
| 4 | Ingestion và RAG | `features/ingestion/service.py`, `ingestion/chunking/*`, `features/rag/planner.py`, `rag/retrieval.py`, `rag/ranking.py`, `rag/service.py`, `nodes/rag.py` | Index 1 file PDF qua `POST /index`, hỏi 3 câu; bật Langfuse để xem từng bước retrieval | RRF gộp hai danh sách xếp hạng thế nào? Vì sao caller không được đổi `top_k`? |
| 5 | Ngữ cảnh và vận hành | `features/chat/service.py`, `context/*`, `graph/resume_routing.py`, `graph/run_repository.py`, `contracts/result_sanitizer.py`, `workers/tasks_janitor.py` | Chạy toàn bộ `pytest`; viết 1 test mới cho một nhánh `ask_again` của `confirm_plan` | Run đang `waiting_user` mà người dùng hỏi câu mới thì sao? Dữ liệu nào bị xoá sau 30 ngày? |

Mẹo đọc code: bắt đầu từ `build_agent_graph` trong `graph/graph.py`, mỗi lần gặp một `add_node`, nhảy vào hàm đó và chỉ đọc phần `return {... "outcome": ...}` trước. `scripts/static_call_graph.py` có sẵn để in sơ đồ gọi hàm.

## Ánh xạ sang POSTAX

POSTAX chỉ cần khoảng 1/4 kiến trúc kinden: một agent **chỉ đọc**, 9 công cụ cố định, không RAG, không lưu hội thoại ở server. Phạm vi này đã được chốt trong spec M13 (`frontend/doc/agent/PROJECT_MODULES_ROADMAP.md` mục 6.13) và `SYSTEM_SPECIFICATION.md` mục 2.9 (BR-AI-01..05).

**Khác biệt nghiệp vụ quyết định thiết kế:**

| Điểm | kinden-me-rag | POSTAX M13 |
| --- | --- | --- |
| Người dùng | Kỹ sư M&E, quản lý dự án (web) | Chủ hộ kinh doanh, chỉ ADMIN có `ai.use` (app Android) |
| Thao tác | Đọc + ghi (có xác nhận) | Chỉ đọc (BR-AI-02) |
| Nguồn trả lời | 14 skill MCP + RAG tài liệu kỹ thuật | 9 công cụ số liệu (M13-R1); không có dữ liệu thì trả đúng "Không tìm thấy dữ liệu trong hệ thống" |
| Lịch sử chat | Server giữ (Postgres, summary + 7 lượt) | App giữ, gửi N lượt gần nhất; server không lưu (M13-R5) |
| Model | gemma4 tự host | Nhà cung cấp ngoài, chưa chốt (M13-R6); bắt buộc ẩn danh trước khi gửi (BR-AI-04) |
| Phạm vi dữ liệu | `project_id`/`vendor_id` tin cậy từ request | `store_id` chỉ lấy từ JWT (BR-SEC-01/02) |
| Thương mại | Không tính lượt | Hạn mức theo gói (`UsageCounter`), lỗi model không trừ lượt |
| API | `POST /chat` stream SSE | `POST /ai/chat` → `{answer, toolsUsed[], usage}`, `GET /ai/usage` |

**Mang sang, bỏ đi, đơn giản hoá:**

| Thành phần kinden | Quyết định cho POSTAX V1 | Lý do |
| --- | --- | --- |
| Outcome-routing StateGraph | **Giữ**, rút còn 4 node: `plan` → `execute` → `answer`, cộng `refuse` | Cùng mô hình tư duy bạn đã học; dễ thêm nhánh ở V2 |
| `ExecutionPlan` + validator | **Giữ**, tối đa 4 bước, whitelist 9 tool | Plan được kiểm tra trước khi chạy; mỗi câu chỉ 2 lần gọi LLM nên chi phí dự đoán được |
| Trusted slots (`_TRUSTED_SLOTS`) | **Giữ**: `store_id`, `user_id` từ token, LLM không bao giờ được truyền | Đây là cách thực thi BR-SEC-02 trong agent |
| `result_sanitizer`, `sanitize_public_text` | **Giữ**, mở rộng thành bộ lọc PII có test | Bắt buộc theo BR-AI-04, tiêu chí nghiệm thu số 3 |
| SKILL.md + frontmatter | **Đơn giản hoá**: 1 file mô tả 9 tool (khi nào dùng, ví dụ câu hỏi tiếng Việt) | 9 tool vừa một prompt, không cần progressive disclosure |
| Two-level routing | **Bỏ** | Chỉ có lợi khi > 10 skill trên model nhỏ |
| MCP client + Keycloak | **Bỏ**: agent là module `backend/app/modules/ai/` gọi thẳng service M11/M2/M7 trong cùng process | POSTAX là một monolith FastAPI, dùng JWT riêng; MCP chỉ cần khi agent tách service |
| Checkpointer, `interrupt`, resume routing, `confirm_plan` | **Bỏ ở V1** | Không có mutation, không hỏi lại nhiều lượt; câu mơ hồ thì trả lời kèm câu hỏi, app gửi lại kèm history |
| RAG lai, ingestion, Qdrant, Elasticsearch, OCR | **Bỏ ở V1**; V2 dùng pgvector + full-text trên Postgres sẵn có, chép `rag/ranking.py` (RRF) | Spec cấm trả lời ngoài dữ liệu hệ thống; chưa có văn bản thuế đã xác minh |
| Celery + Redis | **Bỏ** | Mỗi câu hỏi là một request đồng bộ vài giây |
| SSE `reason`/`answer`/`done` | **Để sau**; V1 trả JSON đúng spec | Có thể thêm stream khi UX cần |
| Langfuse | **Tuỳ chọn**; V1 ghi mỗi lần gọi tool vào bảng audit + log token | BR-AI-03 đã yêu cầu nhật ký; `AuditLog` (`backend/app/db/models/audit.py`) có thể làm `OperationHistory` |

**9 tool V1 và nguồn dữ liệu** (theo M13-R1):

| Tool | Gọi vào | Đã có? |
| --- | --- | --- |
| `get_today_overview` | `/reports/overview` (M11) | Chưa |
| `get_revenue_by_period` | `/reports/revenue` (M11) | Chưa |
| `get_top_products` | `/reports/top-products` (M11) | Chưa |
| `get_low_stock_and_near_expiry` | `GET /products?low_stock&near_expiry` (M2) | Có |
| `get_supplier_debt` | module `suppliers` (M3, đang làm) | Một phần |
| `get_account_balances` | `GET /accounts/summary` | Có |
| `get_pending_invoices` | `GET /orders` (sẽ viết lại ở M5) | Có nhưng chưa an toàn |
| `get_expiring_warranties` | Chưa có module | Chưa |
| `get_current_tax_preview` | `/tax/periods/{p}/preview` (M11) | Chưa (bản `/tax/calculate` hiện tại không dùng được) |

Cảnh báo: controller `orders` và `tax_compliance` hiện không có `require_permission` và không lọc `store_id`; JWT secret mặc định viết cứng trong `backend/app/core/config.py:14`. Agent gọi vào các hàm này sẽ lộ dữ liệu chéo cửa hàng, nên phải vá trước (Phase 0).

## Roadmap triển khai agentic cho POSTAX

V1 là module M13 đúng spec: 5 phase backend nối tiếp, app Android chạy song song, 3 cổng chặn. Cổng G1 phụ thuộc M11 nên tiến độ M11 quyết định ngày ra mắt.

&#91;embedded content: roadmap agentic POSTAX · 6 phase V1, 4 cổng, V2–V3 tuỳ chọn\]

P0 và P1 không phụ thuộc M11 nên làm ngay được; nếu M11 trễ, P2 vẫn viết được tool trên dữ liệu seed rồi nối vào service M11 sau.

Cấu trúc code đề xuất, theo đúng kiểu controller/service/schemas của các module POSTAX hiện có:

```
backend/app/modules/ai/
  controller.py   # POST /ai/chat, GET /ai/usage, require_permission("ai.use")
  service.py      # kiểm tra hạn mức, chạy graph, ghi UsageCounter
  graph.py        # StateGraph: plan -> execute -> answer | refuse; ExecutionPlan
  tools.py        # 9 tool schema cố định; store_id lấy từ CurrentUser
  pii.py          # chỉ giữ các trường được phép trước khi gửi model
  prompts.py      # system prompt + mô tả 9 tool (thay cho SKILL.md)
backend/tests/ai/ # eval 60 câu, test PII, test hỏi chéo cửa hàng
```

Thứ tự node V1 lấy từ kinden nhưng gọn hơn: `plan` gộp việc định tuyến và lập plan trong 1 lần gọi LLM (route ∈ data / pii / ngoài phạm vi / casual); `execute` chạy tối đa 4 tool; `answer` trả câu "không có dữ liệu" bằng code khi evidence rỗng, còn lại gọi LLM lần 2; `refuse` xử lý câu hỏi về cá nhân và ngoài phạm vi.

## Ước lượng thời gian và chi phí

V1 cần khoảng **39 ngày công**: 1 dev full-stack mất \~8 tuần, hoặc 1 backend + 1 Android song song mất \~6 tuần. V1 không cần hạ tầng mới; chi phí chạy là tiền API LLM, từ \~3.000 đến \~120.000 VND mỗi cửa hàng mỗi tháng tuỳ model.

### Công sức theo phase

| Phase | Việc chính | Backend (ngày) | Android (ngày) |
| --- | --- | --- | --- |
| P0 Vá bảo mật | Auth + lọc `store_id` cho orders, tax, reconciliation; bắt buộc `JWT_SECRET_KEY` | 4 | 0 |
| P1 Nền móng | Module `ai/`, client LLM, `UsageCounter`, nhật ký tool, quyền `ai.use`, bộ eval 60 câu | 5 | 0 |
| P2 Tool + PII | 9 tool schema cố định, `store_id` từ token, bộ lọc PII có test | 7 | 0 |
| P3 Agent | Graph 4 node, `ExecutionPlan`, các nhánh từ chối, `AI_UNAVAILABLE` không trừ lượt, chạy eval và chỉnh prompt | 9 | 0 |
| P4 App | `AiChatScreen`, gợi ý nhanh, lịch sử trong Room, hiển thị lượt còn lại và tool đã dùng | 0 | 7 |
| P5 Nghiệm thu + pilot | 6 tiêu chí nghiệm thu M13, test hai cửa hàng hỏi chéo, pilot 5–10 cửa hàng | 5 | 2 |
| **Tổng V1** |  | **30** | **9** |

M11 (báo cáo) không tính vào bảng trên vì nó thuộc roadmap sản phẩm, nhưng P3 không nghiệm thu được nếu M11 chưa xong. Thời gian học 5 tuần ở phần trên có thể chạy song song với P0 và M11.

Chi phí nhân sự = ngày công × đơn giá. Ví dụ với đơn giá giả định 1,2–2,0 triệu VND/ngày: 39 ngày ≈ **47–78 triệu VND**. Thay đơn giá bằng mức thật của nhóm bạn.

### Chi phí LLM

Giả định mỗi câu hỏi gọi LLM 2 lần (plan + answer), tổng \~6.000 token vào và \~1.100 token ra (đã gồm thinking), chưa dùng prompt caching. Giá là giá API trực tiếp của Anthropic (bảng giá cập nhật 2026-10-06); tỷ giá giả định 26.000 VND/USD.

| Model (giá vào / ra mỗi 1M token) | USD/câu | Pilot 5.000 câu/tháng | 100.000 câu/tháng | 1 cửa hàng, 100 câu/tháng |
| --- | --- | --- | --- | --- |
| Claude Haiku 5.5 ($0,10 / $0,50) | $0,00115 | $5,75 | $115 | \~3.000 VND |
| Claude Sonnet 5.5 ($2 / $10) | $0,023 | $115 | $2.300 | \~60.000 VND |
| Claude Opus 5.5 ($4 / $20) | $0,046 | $230 | $4.600 | \~120.000 VND |

Khoảng 3.000 token system prompt + mô tả tool lặp lại mọi câu, nên prompt caching (đọc cache $0,20/1M token trên Sonnet/Opus 5.5) cắt được phần lớn tiền input. Chọn model bằng cách chạy cùng bộ eval 60 câu trên từng model và lấy model rẻ nhất đạt ngưỡng. Con số "1 cửa hàng/tháng" là mốc để đặt `aiQuotaPerMonth` và giá gói.

### Hạ tầng

| Hạng mục | V1 | V2 (RAG văn bản thuế) |
| --- | --- | --- |
| Server, DB | Dùng chung container FastAPI + PostgreSQL 16 hiện có | Thêm extension pgvector vào Postgres sẵn có |
| Vector DB, Elasticsearch, Redis, Celery | Không cần | Không cần với vài trăm trang văn bản |
| Quan sát | Log token + bảng audit | Langfuse nếu cần so sánh prompt |
| Tự host model như kinden | Không khuyến nghị | Chỉ đáng khi lưu lượng lớn hoặc bắt buộc dữ liệu không ra nước ngoài; thuê GPU 24–48 GB thường vài trăm USD/tháng (ước lượng, chưa tra giá) |

V2 (RAG văn bản thuế đã được kế toán xác minh) ước thêm 15–20 ngày công backend. V3 (thao tác ghi có xác nhận, dùng lại `confirm_plan` + checkpointer của kinden) ước thêm 15–20 ngày công và cần sửa BR-AI-02.

## Rủi ro, giả định, câu hỏi mở

Hai rủi ro lớn nhất nằm ngoài phần AI: M11 chưa có và các endpoint hiện tại chưa lọc `store_id`.

| Rủi ro | Hậu quả | Cách giảm |
| --- | --- | --- |
| M11 chưa xong | Agent không có số đúng; tiêu chí nghiệm thu 1 so với `/reports/overview` | Nếu cần ra mắt sớm: bản "M13-lite" chỉ bật 2 tool đã an toàn (tồn kho sắp hết, số dư tài khoản) |
| Rò dữ liệu chéo cửa hàng | Vi phạm BR-SEC-02, mất niềm tin | P0 bắt buộc; test tự động với 2 cửa hàng giả hỏi chéo nhau |
| PII lọt sang model ngoài | Vi phạm BR-AI-04 | Lọc theo danh sách trường **cho phép** (không phải danh sách cấm); test bằng tên và SĐT giả |
| Model bịa số | Chủ hộ kê khai sai | Câu "không có dữ liệu" trả bằng code, không qua LLM; eval so từng con số với tool output |
| Tiếng Việt kém trên model rẻ | Trả lời sai ý | Chọn model bằng eval, không chọn theo giá |
| Vượt chi phí | Lỗ trên gói | Hạn mức theo gói, tối đa 4 tool/câu, log token mỗi request |
| Pháp lý dữ liệu | Chuyển dữ liệu ra nước ngoài | Nhờ tư vấn xác nhận yêu cầu của quy định bảo vệ dữ liệu cá nhân Việt Nam trước khi chọn nhà cung cấp |
| Luật thuế chưa xác minh | Agent giải thích luật sai | V1 không trả lời câu hỏi luật; mục căn cứ pháp lý đang gắn `[XÁC MINH]` |

**Giả định đằng sau các con số:** 100 câu hỏi/cửa hàng/tháng; 2 lần gọi LLM/câu; đơn giá 1,2–2,0 triệu VND/ngày công; tỷ giá 26.000 VND/USD; dev đã học xong lộ trình 5 tuần.

**Câu hỏi cần chốt trước P1:**

- [ ] Nhà cung cấp model và điều khoản xử lý dữ liệu (M13-R6)
- [ ] `aiQuotaPerMonth` cho từng gói
- [ ] App gửi lên tối đa bao nhiêu lượt lịch sử (N trong M13-R5)
- [ ] Dùng `AuditLog` hiện có làm `OperationHistory` hay tạo bảng mới
- [ ] Module nào sở hữu dữ liệu bảo hành (tool `get_expiring_warranties`)
- [ ] Ngày dự kiến M11 xong, vì đó là cổng vào P3
