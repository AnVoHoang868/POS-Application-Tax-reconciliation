# M11 — opening-inventory: Tồn kho, máy móc đầu kỳ cho 01/BK-HTK

Trạng thái: **v0.2, 17/11/2026.** Chủ dự án đã chốt Q-OI-01, 02, 03, 05 (bản điều phối chuyển lại cùng ngày) và đồng ý Q-OI-04, 06, 07 theo bản nháp. Các chỗ còn ghi [NHÁP] ở dưới nay đã được chấp thuận theo các quyết định đó; chỉ giữ nhãn để truy nguồn.
Quyết định v0.2: (1) chỉ `GET, PUT /tax/opening-inventory/{as_of_date}` (PUT thay toàn bộ), không thêm endpoint; (2) ghi cần `tax.manage`, đọc cần `tax.view` hoặc `tax.manage` cộng `product.write`, audit `OPENING_INVENTORY_UPDATE` chấp nhận; (3) khóa nếu bất kỳ quý nào của năm `as_of_date` đã `FINALIZED`/`SUBMITTED`, mã `TAX_PERIOD_FINALIZED`; (4) bỏ gợi ý tự động từ sổ kho (lộ giá vốn); (5) chặn ngày tương lai, không bắt buộc hồ sơ thuế, người sau thắng, tối đa 500 dòng, không trùng tên.
**Lệch ADR 7.3 (architect sửa sau):** ADR 7.3 ghi GET chỉ cần `view` và có "gợi ý dòng INVENTORY tính từ sổ kho khi chưa có bản lưu"; v0.2 đổi GET cần thêm `product.write` và bỏ gợi ý; ADR 7.4 cần thêm audit `OPENING_INVENTORY_UPDATE`.
Nguồn: `m11-spec.md` mục 7, mục 16 điểm 1, 14, 15, 24, 43 đến 49; ADR `adr-m11-0001-tinh-thue-hkd.md` mục 3.2 (bảng `tax_opening_inventory_items`), 7.3 (API), 7.4 (audit), 8 (khóa kỳ); `DATABASE_SPECIFICATION`; mã `backend/app/db/models/tax.py`, `collector/books_cash.py`, `books/bk_forms.py`.

## Hiện trạng
- Bảng `tax_opening_inventory_items` có sẵn; bộ đọc `collect_opening_inventory` và sổ BK_HTK có sẵn. **Chưa có API ghi** và chưa có API đọc riêng.
- ADR 7.3 đã ghi một đường dẫn: `GET, PUT /tax/opening-inventory/{as_of_date}` (GET quyền view, PUT quyền manage, PUT thay toàn bộ danh sách; GET chưa có bản đã lưu thì gợi ý dòng `INVENTORY` tính từ sổ kho).
- BK_HTK là bảng kê **chuyển tiếp một lần** khi chuyển sang tính theo lợi nhuận (ND68 Điều 18.4), không phải bảng kê định kỳ (spec mục 16 điểm 24).

## UC-OI-01: Xem tồn đầu kỳ theo cửa hàng và ngày chốt
- Actor chính: ADMIN, hoặc người được ủy quyền `product.write` cùng `tax.view`/`tax.manage`. Phụ: không.
- Cờ quyền cần: `tax.view` hoặc `tax.manage`, **và `product.write`** [NHÁP]. Lý do: dữ liệu là giá trị tồn từng mặt hàng; BK_HTK đã bị chặn bằng `product.write` (điểm 47, mức HIGH của security). Nếu GET chỉ cần `tax.view` như ADR 7.3 thì `tax.view` xem được giá vốn qua ngả khác, phá quyết định đó.
- Gói / tính năng (mục 3.4 SYSTEM_SPECIFICATION): tính năng thuế M11; đọc được cả khi thuê bao `EXPIRED` (điểm 15).
- Tiền điều kiện: người dùng thuộc cửa hàng; mọi truy vấn lọc theo `store_id` của người dùng.
- Hậu điều kiện: không ghi dữ liệu.
- Luồng chính: 1. Người dùng chọn `as_of_date`. 2. Hệ thống trả các dòng của cửa hàng có `as_of_date` đó, sắp theo `type`, tên (collation "C"), `id`, kèm tổng thành tiền.
- Luồng thay thế: A1 (bước 2) chưa có dòng nào → trả danh sách rỗng; **không tự gợi ý từ sổ kho** [NHÁP, khác ADR 7.3, xem Q-OI-05]. A2 liệt kê theo năm [NHÁP]: xem Q-OI-01.
- Luồng ngoại lệ: E1 thiếu cờ → 403 `PERMISSION_DENIED`. E2 `as_of_date` sai định dạng → 400 `VALIDATION_FAILED`.
- Quy tắc nghiệp vụ: BR-OI-01 thành tiền dòng = `round_half_up(quantity × unit_value)` (đúng `bk_forms.py`), làm tròn một lần ở dòng; tổng = tổng các dòng đã làm tròn. BR-OI-02 không bao giờ trả dòng của cửa hàng khác; id của cửa hàng khác không được lộ (404 hoặc rỗng).
- Biên và số liệu: `quantity` 3 chữ số thập phân; `unit_value` số nguyên đồng.
- Dữ liệu nhạy cảm: `unit_value`, thành tiền. Vai trò được xem: người có `product.write` và (`tax.view` hoặc `tax.manage`).
- Tiêu chí chấp nhận:
  - AC-OI-01 Given cửa hàng A có 2 dòng ngày 2026-12-31 (INVENTORY 10,500 × 12.000 và MACHINE 1 × 5.000.000) When người có `tax.view` và `product.write` gọi GET ngày đó Then nhận 2 dòng, thành tiền 126.000 và 5.000.000, tổng 5.126.000.
  - AC-OI-02 Given người chỉ có `tax.view` (không có `product.write`) When gọi GET Then 403 `PERMISSION_DENIED`, không có dòng nào trong phản hồi.
  - AC-OI-03 Given cửa hàng B có dòng ngày 2026-12-31 When người của cửa hàng A gọi GET ngày đó Then không thấy dòng của B.
  - AC-OI-04 Given thuê bao `EXPIRED` When GET Then 200 và đủ dữ liệu.
  - AC-OI-05 Given ngày không có dòng When GET Then 200 với danh sách rỗng và tổng 0.
  - AC-OI-06 Given `as_of_date` = `2026-13-01` When GET Then 400 `VALIDATION_FAILED`.
- Truy vết: ADR 7.3; spec mục 16 điểm 15, 24, 47; DB: `tax_opening_inventory_items` (`store_id`, `as_of_date`, `item_name`, `unit`, `quantity`, `unit_value`, `type`).

## UC-OI-02: Tạo, sửa, xóa tồn đầu kỳ (PUT thay toàn bộ danh sách của một ngày)
- Actor chính: ADMIN, hoặc MANAGER được ủy quyền. Phụ: không (không có bước duyệt).
- Cờ quyền cần: **`tax.manage`** (chọn một) [NHÁP]. Lý do: mọi thao tác ghi dữ liệu thuế đều dùng `tax.manage` (ADR 7.3, điểm 14), nên QA chỉ phải kiểm một ma trận; `tax.manage` mặc định chỉ ADMIN, nên giá vốn không lộ rộng. Phương án thay thế `product.write`: phù hợp vì là giá vốn, nhưng cờ này MANAGER hay có sẵn, cho phép người không có quyền thuế sửa số liệu nộp thuế. Ghi chú: để không ghi được thứ không đọc được, người gọi PUT cần xem được dữ liệu; xem Q-OI-02 (yêu cầu thêm `product.write` ở PUT hay không).
- Gói / tính năng: M11; thuê bao `EXPIRED` → ghi bị chặn 403 `SUBSCRIPTION_READ_ONLY` (điểm 15, danh sách thao tác bị chặn đã có "tồn đầu kỳ").
- Tiền điều kiện: cửa hàng có hồ sơ thuế năm của `as_of_date`? [NHÁP: không bắt buộc, xem Q-OI-06]; tờ khai quý của năm `as_of_date` chưa bị chốt (khóa kỳ bên dưới).
- Hậu điều kiện: danh sách của (`store_id`, `as_of_date`) bằng đúng danh sách trong request; dòng vắng bị xóa; một bản ghi audit.
- Đường dẫn: `PUT /tax/opening-inventory/{as_of_date}` (đã có trong ADR 7.3; không đặt đường dẫn mới). Tạo, sửa, xóa từng dòng riêng lẻ **không có endpoint**; làm bằng cách gửi lại cả danh sách (dòng mới = thêm, dòng đổi = sửa, dòng vắng = xóa) [NHÁP, Q-OI-01].
- Trường nhập (thân request: `{items: [...]}`):

| Trường | Bắt buộc | Định dạng, miền giá trị |
|---|---|---|
| `as_of_date` (đường dẫn) | Có | `YYYY-MM-DD`, ngày lịch hợp lệ; không sau hôm nay giờ VN [NHÁP, Q-OI-04]; năm từ 2026 trở đi [NHÁP] |
| `items` | Có | Mảng 0 đến 500 phần tử [NHÁP]; mảng rỗng = xóa toàn bộ dòng của ngày |
| `items[].id` | Có | UUIDv7 do máy khách sinh; không trùng trong cùng request |
| `items[].item_name` | Có | Chuỗi sau khi cắt khoảng trắng đầu cuối: 1 đến 255 ký tự; không trùng (không phân biệt hoa thường) trong cùng `as_of_date` và `type` [NHÁP] |
| `items[].unit` | Không | Chuỗi 1 đến 50 ký tự hoặc null; chuỗi rỗng coi là null |
| `items[].quantity` | Có | Số thập phân, **tối đa 3 chữ số sau dấu phẩy**, `> 0`, tối đa 15 chữ số phần nguyên (NUMERIC(18,3)); gửi dạng chuỗi hoặc số JSON, không làm tròn ngầm: có 4 chữ số thập phân → 400 |
| `items[].unit_value` | Có | **Số nguyên VNĐ** `≥ 0`, tối đa 20 chữ số (NUMERIC(20,0)); số có phần thập phân → 400 |
| `items[].type` | Có | `INVENTORY` hoặc `MACHINE` |

- Luồng chính: 1. Người dùng nhập danh sách và gửi PUT. 2. Hệ thống kiểm cờ quyền, thuê bao, định dạng. 3. Hệ thống khóa hồ sơ thuế của cửa hàng và năm (`FOR SHARE`, theo mẫu ADR mục 8) rồi kiểm khóa kỳ. 4. Hệ thống so với danh sách đã lưu theo `id`, thêm, sửa, xóa trong **một giao dịch**. 5. Ghi audit. 6. Trả danh sách mới và tổng thành tiền.
- Luồng thay thế: A1 (bước 4) mọi `id` và nội dung giống hệt đã lưu → 200, **không ghi gì, không ghi audit** (cùng id cùng nội dung trả kết quả cũ, quy ước dự án). A2 (bước 4) `items` rỗng → xóa mọi dòng của ngày, audit ghi số dòng bị xóa.
- Luồng ngoại lệ (mã lỗi):
  - E1 thiếu cờ → 403 `PERMISSION_DENIED`.
  - E2 thuê bao `EXPIRED` → 403 `SUBSCRIPTION_READ_ONLY`.
  - E3 sai trường (rỗng, quá dài, `quantity` ≤ 0 hoặc quá 3 chữ số thập phân, `unit_value` âm hoặc lẻ, `type` lạ, `id` không phải UUID, trùng `id` hoặc trùng tên trong request, quá 500 dòng) → 400 `VALIDATION_FAILED` kèm tên trường; **cả request bị từ chối, không ghi dòng nào**.
  - E4 quý nào của năm `as_of_date` có tờ khai bản mới nhất ở trạng thái `FINALIZED` hoặc `SUBMITTED` → **409 `TAX_PERIOD_FINALIZED`** (mã đã dùng cho chi phí, `services/tax_period_lock.py`) [NHÁP: tái dùng mã, Q-OI-03].
  - E5 `id` đã tồn tại ở **cửa hàng khác** hoặc ở `as_of_date` khác của cùng cửa hàng → 409 `DUPLICATE_REQUEST` [NHÁP]; thông báo không nêu cửa hàng nào.
  - E6 hai người PUT cùng ngày cùng lúc → các PUT tuần tự hóa nhờ khóa hồ sơ thuế; PUT sau thắng (thay toàn bộ), cả hai thành công, mỗi cái có audit [NHÁP, Q-OI-07].
  - E7 mất mạng sau khi bấm → máy khách gửi lại cùng thân (cùng `id`): kết quả như A1 hoặc như lần đầu, không nhân đôi dòng.
- Khóa kỳ (yêu cầu chủ dự án): tờ khai quý của năm `as_of_date` đã `FINALIZED` thì không tạo, sửa, xóa. Lý do [NHÁP]: BK_HTK là bản chụp của biểu mẫu đã nộp (ADR 3.2). Hệ quả: người dùng muốn sửa phải khai bổ sung (`amend`) tạo DRAFT mới; khi bản mới nhất của mọi quý là DRAFT thì mở khóa. Cách đọc "mọi quý của năm" thay vì "chỉ quý chứa `as_of_date`": theo lời chủ dự án, xem Q-OI-03.
- Quy tắc nghiệp vụ:
  - BR-OI-03 PUT thay toàn bộ danh sách của (`store_id`, `as_of_date`); các ngày khác không đổi.
  - BR-OI-04 thành tiền = `round_half_up(quantity × unit_value)`, tính khi đọc, **không lưu**.
  - BR-OI-05 `id` do máy khách sinh (UUIDv7); cùng `id` cùng nội dung → kết quả cũ, không ghi trùng. Cùng `id` khác nội dung (cùng cửa hàng, cùng ngày) → là sửa dòng đó, không phải lỗi, vì PUT là thay toàn bộ.
  - BR-OI-06 kiểm khóa kỳ chạy sau kiểm quyền, thuê bao, định dạng, trước khi ghi; bước "không đổi gì" (A1) chạy **trước** khóa kỳ, nên gửi lại cùng nội dung vào năm đã chốt vẫn trả 200 [NHÁP, khớp mẫu `PUT /tax/expenses/{id}/document`].
  - BR-OI-07 số liệu này không ảnh hưởng số tiền VAT/TNCN của tờ khai (chỉ in ở BK_HTK) [NHÁP, cần xác nhận với engine].
  - BR-OI-08 ghi audit `module = "TAX"`, hành động `OPENING_INVENTORY_UPDATE` [NHÁP: tên hành động mới, ADR 7.4 chưa có; Q-OI-02], kèm `as_of_date`, số dòng trước và sau, tổng thành tiền trước và sau, danh sách `id` thêm, sửa, xóa; **không ghi đơn giá từng dòng** ra log ứng dụng.
- Biên và số liệu: 0 và 500 dòng hợp lệ, 501 lỗi [NHÁP]; `item_name` 255 ký tự hợp lệ, 256 lỗi; `unit` 50 hợp lệ, 51 lỗi; `quantity` 0,001 hợp lệ, 0 và 0,0001 lỗi, 999.999.999.999.999,999 hợp lệ, 1.000.000.000.000.000 lỗi; `unit_value` 0 hợp lệ, −1 lỗi; ngày hôm nay hợp lệ, ngày mai lỗi [NHÁP].
- Ví dụ số: PUT ngày 2026-12-31 với 3 dòng: (a) INVENTORY "Gạo ST25" kg 10,500 × 12.000 = 126.000; (b) INVENTORY "Nước mắm" chai 3,333 × 25.000 = 83.325; (c) MACHINE "Tủ lạnh" cái 1 × 5.000.000 = 5.000.000. Tổng INVENTORY 209.325, MACHINE 5.000.000, tổng chung 5.209.325. Gửi lại đúng thân → 200, không audit mới. Gửi lại với dòng (a) đổi `quantity` 11 → thành tiền 132.000, audit mới ghi 1 dòng sửa. Dòng làm tròn: 2,5 × 1.001 = 2.502,5 → 2.503.
- Dữ liệu nhạy cảm: đơn giá và thành tiền, vai trò xem như UC-OI-01.
- Tiêu chí chấp nhận:
  - AC-OI-07 Given người có `tax.manage`, cửa hàng chưa có dòng ngày 2026-12-31 When PUT 3 dòng ở ví dụ trên Then 200, GET trả 3 dòng, tổng 5.209.325 và có 1 bản ghi audit `OPENING_INVENTORY_UPDATE` ghi 3 `id` thêm.
  - AC-OI-08 Given đã lưu 3 dòng When PUT lại đúng thân đó Then 200, dữ liệu không đổi và **không** có bản ghi audit mới.
  - AC-OI-09 Given đã lưu 3 dòng When PUT chỉ 2 dòng (bỏ dòng (c)) Then dòng (c) bị xóa, GET trả 2 dòng, audit ghi 1 `id` xóa.
  - AC-OI-10 Given đã lưu dòng When PUT `items` rỗng Then GET trả rỗng, tổng 0, audit ghi số dòng bị xóa.
  - AC-OI-11 Given người không có `tax.manage` When PUT Then 403 `PERMISSION_DENIED`, dữ liệu không đổi.
  - AC-OI-12 Given thuê bao `EXPIRED` When PUT Then 403 `SUBSCRIPTION_READ_ONLY`, dữ liệu không đổi.
  - AC-OI-13 Given `quantity` = 0,0001 (hoặc 0, hoặc −1) When PUT Then 400 `VALIDATION_FAILED`, `details` nêu `items[i].quantity`, không dòng nào của request được ghi.
  - AC-OI-14 Given `unit_value` = 12.000,5 When PUT Then 400 `VALIDATION_FAILED`.
  - AC-OI-15 Given `type` = `OTHER` hoặc `item_name` 256 ký tự hoặc `unit` 51 ký tự When PUT Then 400 `VALIDATION_FAILED`.
  - AC-OI-16 Given hai dòng cùng `id` trong một request When PUT Then 400 `VALIDATION_FAILED`, không ghi.
  - AC-OI-17 Given quý 1 năm 2026 có tờ khai bản mới nhất `FINALIZED` When PUT ngày 2026-12-31 với nội dung khác Then 409 `TAX_PERIOD_FINALIZED`, dữ liệu và audit không đổi.
  - AC-OI-18 Given cùng điều kiện AC-OI-17 và nội dung PUT giống hệt đã lưu When PUT Then 200, không audit mới (BR-OI-06).
  - AC-OI-19 Given quý đã chốt rồi khai bổ sung tạo DRAFT (`amendment_no + 1`) cho mọi quý đã chốt When PUT nội dung khác Then 200 [NHÁP, phụ thuộc Q-OI-03].
  - AC-OI-20 Given `id` của một dòng đang thuộc cửa hàng B When cửa hàng A PUT dòng có `id` đó Then 409 `DUPLICATE_REQUEST`, dữ liệu của B không đổi và phản hồi không có tên hay số liệu của B.
  - AC-OI-21 Given ngày mai (giờ VN) When PUT Then 400 `VALIDATION_FAILED` [NHÁP].
  - AC-OI-22 Given hai PUT cùng ngày cùng lúc với hai danh sách khác nhau When cả hai hoàn tất Then GET trả đúng một trong hai danh sách đầy đủ (không trộn), và có đúng 2 bản ghi audit [NHÁP].
  - AC-OI-23 Given PUT ngày 2026-12-31 thành công When mở BK_HTK từ 2026-12-31 đến 2026-12-31 bằng người có `product.write` Then sổ có mục "Tồn kho, máy móc, thiết bị tại ngày 2026-12-31" với đúng các dòng và tổng chung 5.209.325.
- Dữ liệu liên quan: bảng `tax_opening_inventory_items` (`id` PK, `store_id` FK `stores.id`, `as_of_date`, `item_name`, `unit`, `quantity`, `unit_value`, `type`; ràng buộc `ck_tax_opening_inventory_quantity`, `ck_tax_opening_inventory_unit_value`, `ck_tax_opening_inventory_type`; chỉ mục `ix_tax_opening_inventory_store_date`); `tax_declarations` (đọc trạng thái để khóa kỳ); `tax_profiles` (khóa `FOR SHARE`); `OperationHistory` (audit).
- Truy vết: spec mục 7, mục 16 điểm 1, 14, 15, 24, 47; ADR 3.2, 7.3, 7.4, 8, 12.2 L8; DB spec bảng tồn đầu kỳ.

## Câu hỏi mở
- **ĐÃ CHỐT 17/11/2026:** Q-OI-01 (GET/PUT thay toàn bộ, không thêm endpoint; không có CRUD từng dòng hay liệt kê theo năm riêng), Q-OI-02 (ghi `tax.manage`; đọc `tax.view`/`tax.manage` + `product.write`; audit `OPENING_INVENTORY_UPDATE` chấp nhận), Q-OI-03 (khóa nếu bất kỳ quý nào của năm đã FINALIZED/SUBMITTED, mã `TAX_PERIOD_FINALIZED`), Q-OI-05 (bỏ gợi ý từ sổ kho). **Chấp thuận theo bản nháp:** Q-OI-04 (chặn ngày tương lai), Q-OI-06 (không bắt buộc hồ sơ thuế), Q-OI-07 (người sau thắng; 500 dòng; không trùng tên). Không còn câu hỏi mở của UC này. Một điểm nhỏ chưa nêu trong quyết định: khi chỉ có tờ khai năm (`ANNUAL_SETTLEMENT`) FINALIZED mà không có quý nào FINALIZED thì khóa hay không (mặc định BA: không khóa, theo chữ "quý").
- (Nội dung gốc Q-OI-01) Chủ dự án muốn tạo, sửa, xóa **từng dòng** và liệt kê **theo năm**. ADR 7.3 chỉ có `GET, PUT /tax/opening-inventory/{as_of_date}` (thay toàn bộ theo ngày). BA không đặt endpoint mới. Chọn: (a) giữ PUT thay toàn bộ như spec này, liệt kê theo năm bằng cách mở rộng GET (cần ADR sửa) hay (b) thêm endpoint theo dòng và theo năm (cần ADR sửa)?
- Q-OI-02: Quyền ghi: spec chọn `tax.manage`. Có yêu cầu thêm `product.write` ở PUT và GET không? Tên hành động audit `OPENING_INVENTORY_UPDATE` có chấp nhận không (ADR 7.4 phải thêm)?
- Q-OI-03: Khóa kỳ theo "mọi quý của năm" hay chỉ quý chứa `as_of_date`? Tái dùng mã `TAX_PERIOD_FINALIZED` (đã định nghĩa cho chi phí, nghĩa "không thêm, hủy hay sửa chi phí") hay mã riêng? Khi chỉ có tờ khai năm (`ANNUAL_SETTLEMENT`) đã chốt thì khóa không?
- Q-OI-04: Có cho `as_of_date` ở tương lai và lùi tối đa bao nhiêu? Spec [NHÁP] chặn ngày tương lai, không chặn lùi.
- Q-OI-05: ADR 7.3 nói GET chưa có bản lưu thì **gợi ý dòng INVENTORY từ sổ kho**. Gợi ý này lộ giá vốn; spec này bỏ gợi ý (GET trả rỗng). Giữ ADR hay bỏ? Nếu giữ, mô tả công thức gợi ý (giá bình quân di động tại cuối ngày `as_of_date`, giống S2d).
- Q-OI-06: Có bắt buộc hồ sơ thuế năm (`tax_profiles`) và phương pháp `PROFIT_BASED` mới cho nhập tồn đầu kỳ không (vì BK_HTK chỉ cần khi chuyển sang tính theo lợi nhuận)?
- Q-OI-07: Hai người cùng PUT một ngày: "người sau thắng" có chấp nhận không, hay cần khóa lạc quan (phiên bản)? Giới hạn 500 dòng và quy tắc không trùng tên có chấp nhận không?
