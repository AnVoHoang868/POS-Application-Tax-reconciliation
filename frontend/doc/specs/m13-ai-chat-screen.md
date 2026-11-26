# M13: màn chat trợ lý AI trên Android (bản nháp để duyệt)

Ngày 2026-11-26. Làm màn chat cho backend M13 đã có (`POST /ai/chat`, `GET /ai/usage`). Chỉ Android; backend không đổi.
`AiChatScreen.kt` hiện chỉ là hàm rỗng, menu Thêm đã có dòng "Trợ Lý Thông Minh Hộ Kinh Doanh" nhưng chưa dẫn tới màn thật.

## 1. Quyết định chủ dự án (26/11/2026)
- Được làm màn này. Nhánh `feature/ai-chat-screen`, tách khỏi nhánh sổ sách.
- Lối vào **không** chỉ là một dòng menu Thêm (trông xấu): dùng nút nổi trên Tổng quan, mở màn chat riêng.
- URL máy chủ thật là `https://api.pos-tax.vn/api/v1/` (đã đúng ở bản release). Máy chủ hiện chỉ chạy bản có **M10 và M13**,
  chưa có M11.

## 2. Hợp đồng API (đọc từ `backend/app/modules/ai/`)
| Việc | Endpoint | Ghi chú |
|---|---|---|
| Hỏi | `POST /ai/chat` body `{message, history[{role: user|assistant, content}]}` | `message` 1 đến 1000 ký tự; `history` tối đa 50 lượt, mỗi lượt tối đa 4000 ký tự; backend chỉ dùng 6 lượt gần nhất và **không lưu nội dung** |
| Mức dùng | `GET /ai/usage` | `{period, used, limit}` theo giờ Việt Nam |
- Trả lời: `{answer, tools_used[], citations[{n, doc_number, doc_title, article, clause?, amended_by?}], usage}`. `[n]` trong
  `answer` khớp `citations[].n`.
- Quyền `ai.use`: hiện chỉ ADMIN có. Mỗi câu trả lời trừ 1 lượt trong tháng.
- Lỗi: `400 AI_MESSAGE_TOO_LONG`, `403 QUOTA_EXCEEDED` (kèm limit và used), `503 AI_UNAVAILABLE` (không trừ lượt).
- Mỗi câu hỏi có thể mất tới khoảng 60 giây (hai lần gọi mô hình): dùng `@LongTimeout(readSeconds = 90)`.

## 3. Lối vào
- Nút nổi (FAB) "Hỏi trợ lý" ở góc dưới phải của Tổng quan, chỉ khi có `ai.use`. Không che thanh điều hướng dưới.
- Giữ dòng ở menu Thêm làm lối phụ, nhưng đổi tên ngắn "Trợ lý AI" và dẫn tới cùng màn.
- Không thêm tab thanh dưới.

## 4. Bố cục màn chat
1. `AppHeroTopBar`: Back, "Trợ lý AI", phụ đề "Còn {n}/{limit} lượt tháng này" (từ `GET /ai/usage`, cập nhật theo `usage` của mỗi câu trả lời).
2. Danh sách tin nhắn (`LazyColumn`, cuộn xuống tin mới nhất): bong bóng người dùng bên phải, trợ lý bên trái.
3. Khi chưa có tin nhắn: thẻ chào ngắn + vài chip gợi ý (bấm là gửi ngay): "Doanh thu tháng này?", "Quý này tôi nộp bao nhiêu thuế?",
   "Hàng nào sắp hết?", "Hộ kinh doanh trên 1 tỷ có phải dùng hóa đơn điện tử không?". Chỉ là chuỗi gợi ý, không gọi API.
4. Dưới câu trả lời có `citations`: hàng chip "[1] 141/2026/NĐ-CP, Điều 5"; bấm mở rộng ra tiêu đề văn bản, điều, khoản,
   và dòng "Đã sửa bởi ..." nếu có `amended_by`. Không có `citations` thì không hiện hàng này.
5. Câu trả lời dài: chữ chọn được (sao chép), không cắt.
6. Ô nhập ghim đáy (`imePadding`), nút Gửi 48dp, đếm ký tự khi còn dưới 100 ký tự tới giới hạn 1000; vượt thì nút Gửi mờ.
7. Khi đang chờ: bong bóng "Đang trả lời..." với chấm động; nút Gửi khóa; không gửi hai câu cùng lúc (chống bấm đúp, id gửi đồng bộ).

## 5. Trạng thái và lỗi
| Tình huống | Hiển thị |
|---|---|
| Mất mạng | Biểu ngữ "Cần có mạng để hỏi trợ lý"; ô nhập vẫn gõ được, nút Gửi mờ |
| `QUOTA_EXCEEDED` | Thẻ "Bạn đã dùng hết {limit} lượt tháng này" kèm tháng; khóa ô nhập đến hết kỳ |
| `AI_UNAVAILABLE` (503) | Bong bóng lỗi "Trợ lý đang bận, lượt hỏi chưa bị tính. Hãy thử lại", kèm nút "Thử lại" gửi lại đúng câu đó |
| `AI_MESSAGE_TOO_LONG` | Báo dưới ô nhập (đã chặn trước ở app, đây chỉ là dự phòng) |
| Hết thời gian chờ | Như 503, câu "Chờ lâu quá" |
| Không có `ai.use` | `NoPermission`, không hiện FAB |
| Lỗi tải `usage` | Ẩn dòng phụ đề, không chặn chat |

## 6. Kiến trúc (theo AGENT_FRONTEND)
DTO `AiChatDtos` → mapper → domain `AiAnswer`, `AiCitation`, `AiUsage` → `AiRepository` → `AskAiUseCase`, `GetAiUsageUseCase`
→ `AiChatViewModel` (State/Event/Effect) → `AiChatScreen`. Lịch sử hội thoại chỉ giữ trong ViewModel (`SavedStateHandle` tối đa
50 lượt), **không ghi ra đĩa**. `AiApiService` mới (`@POST("ai/chat")` có `@LongTimeout`). Chuỗi vào `strings_m13_ai.xml`, tiền tố
`m13_ai_`. Không hardcode chữ, màu, cỡ chữ.

## 7. Cách thử với máy chủ thật
- Đăng nhập bằng tài khoản **trên máy chủ thật** (token của máy chủ local sẽ bị máy chủ thật từ chối).
- Máy chủ chỉ có M10 và M13, nên các màn M11 (thuế, hóa đơn điện tử, sổ) sẽ lỗi 404 ở đó cho đến khi deploy bản mới. Chỉ thử màn chat.
- Bản debug: `.\gradlew.bat assembleDebug -PposBaseUrl=https://api.pos-tax.vn/api/v1/`.
- Thử nội dung câu trả lời thật phụ thuộc máy chủ có `AI_LLM_PROVIDER=anthropic|gemini` và khóa API; mặc định là `fake`.
- Phát triển giao diện trước trên backend local (mô hình giả), thử máy chủ thật sau cùng.

## 8. Đã xác nhận (chủ dự án, 26/11/2026)
- Máy chủ thật dùng **Gemini** và đã có khóa API thật: câu trả lời trên máy chủ thật là câu trả lời thật.
- Không có sẵn tài khoản ADMIN trên máy chủ thật: tạo **cửa hàng mới** trên máy chủ thật để thử.

## 9. Chưa biết
- Retriever trên máy chủ thật (pgvector hay giả: embedding cần nhiều RAM hơn máy chủ có), nên phần trích dẫn pháp lý có thể trống.
- Đội M13 có đổi hợp đồng API sau lần gộp này không.
