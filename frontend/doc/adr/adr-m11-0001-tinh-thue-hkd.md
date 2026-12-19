# ADR-M11-0001: Kiến trúc M11 Tính thuế hộ kinh doanh và hóa đơn điện tử mô phỏng

- Trạng thái: **Đề xuất**. Dev làm theo được ngay: mỗi điểm chưa chốt (mục 11) đều có phương án mặc định.
- Ngày: 2026-11-16. Tác giả: Solution Architect. Nhánh đã đọc: `feature/m11` (sau merge #13). Migration head lúc đọc: `b9d1f3a5c7e2` (`m13_ai_chunks_amended_by`).
- Bản sửa 1 (2026-11-16, sau quyết định chủ dự án và triển khai S1, S2):
  - Giảm 30% làm tròn trên số lũy kế đã làm tròn (spec 3.7); `PIT_REDUCTION_30` có hiệu lực 29/10/2026–31/12/2027 nhưng chỉ xét năm thuế.
  - Thêm mã lỗi bộ luật (`TAX_RULE_SET_NOT_FOUND`, `TAX_RULE_SET_MISSING`); làm rõ quy tắc engine (giảm 20% theo quý của bucket, cảnh báo ngưỡng không lặp, khóa các quý sau khi vượt 3 tỷ, quyết toán ≤ 1 tỷ, `ValueError`, cảnh báo mới).
  - `codes.py` chuyển về `engine/`; test engine ở `tests/tax/engine/`.
  - Phân quyền theo cờ; `ensure_feature` fail-closed.
  - `RULE_SET_ID` cố định; S2 chỉ có `GET /rule-sets/current`; việc xóa module cũ chờ chủ dự án.
- Ghi chú 2026-11-18 (quyết định chủ dự án, spec v2.8 điểm 51): TNCN mặc định chỉ theo doanh thu. Cờ `TAX_PROFIT_METHOD_ENABLED` (mặc định false) chặn PROFIT_BASED ở tầng service (`service/scope.py`); engine, mục 3.2 và 5 giữ nguyên để bật lại. Mã lỗi mới `TAX_PROFIT_METHOD_UNSUPPORTED` (422) thêm vào mục 7.5; doanh thu năm trước > 3 tỷ không tự ép PROFIT_BASED mà trả `scope_status = OUT_OF_SCOPE` và chặn tờ khai bằng `TAX_OUT_OF_SCOPE`.
- Bản sửa 3 (2026-11-16, theo triển khai S4):
  - Mục 3.2: quy tắc chọn phương pháp mới (ép `FORCED_OVER_3B`, khóa chỉ cho `CHOSEN`, mâu thuẫn với năm Y+1 → `TAX_METHOD_LOCKED`, cảnh báo `METHOD_CONFLICT`); doanh thu năm trước lấy số lớn hơn giữa dữ liệu và số nhập tay; `PUT` hồ sơ thay toàn bộ.
  - Mục 8: thứ tự khóa `tax_profiles` → `expenses`.
  - Engine bản 2: ngành không hỗ trợ chỉ bị loại khỏi phần thuế (`excluded_industries`); `OVER_PCT_MAX` phát một lần.
  - Khóa kỳ M9 làm ở S5; thêm checklist phát hành; ghi ca QA về hạn đăng ký.
- Bản sửa 2 (2026-11-16, theo triển khai S3):
  - Lỗi chứng từ trả 400; `POST /expenses` có trường chứng từ thì cần `tax.manage`; `PUT` chứng từ không đổi là no-op.
  - `require_feature` đặt sau bước kiểm quyền.
  - Thêm `duplicate_document_refs` / `DUPLICATE_DOCUMENT_REF`; chỉ chế độ `RETURN_DATE` đã cài.
  - Collector chuyển sang S3; ghi giới hạn ngưỡng 5 triệu; thêm câu hỏi Q-I.
- Đầu vào: `frontend/doc/specs/m11-spec.md` v2.3 (**nguồn chuẩn**; chủ dự án chốt: một cửa hàng = một hộ, chỉ `DISTRIBUTION`, kỳ khai quý, `amendment_no`/`supersedes_id`, hóa đơn điện tử + `einvoice-mock` thuộc M11, giữ cờ giảm VAT 20%, snake_case). SYSTEM_SPECIFICATION (SS), PROJECT_MODULES_ROADMAP (RM), DATABASE_SPECIFICATION (DB) chỉ dùng cho quy ước, bất biến, phân quyền, gói.
- Thứ tự ưu tiên khi mâu thuẫn: quyết định chủ dự án > spec M11 v2.3 > ADR này > RM/SS/DB. Mọi chỗ ADR lệch spec có chủ ý đều nằm ở mục 12.2.

## Mục lục
1. Tóm tắt quyết định
2. Cấu trúc module và quy tắc phụ thuộc
3. Lược đồ dữ liệu
4. Kế hoạch migration, seeder, dọn module cũ
5. Hợp đồng engine và 4 ca vàng
6. Collector
7. Service, API, phân quyền, gói
8. Ranh giới giao dịch và khóa
9. Hóa đơn điện tử: provider, outbox, worker, `einvoice-mock`
10. Thứ tự giao việc cho dev-backend
11. Câu hỏi cho chủ dự án
12. Mâu thuẫn spec với mã/tài liệu; lệch spec có chủ ý
13. NFR và rủi ro
14. Hệ quả

---

## 1. Tóm tắt quyết định

| Mã | Quyết định |
|---|---|
| D-01 | Module mới `backend/app/modules/tax/` gồm `rules`, `engine`, `collector`, `service`, `einvoice`, `books`, `api`. `engine` là Python thuần (chỉ thư viện chuẩn). `collector` là nơi duy nhất trong M11 truy vấn bảng của module khác. |
| D-02 | Tiền ở bảng mới: `NUMERIC(20,0)` (theo spec), Python `Decimal`; thuế suất `NUMERIC(6,4)`. Khóa: `UUID` (UUIDv7 do máy chủ sinh); bảng tham số luật dùng khóa ghép. Tên bảng số nhiều theo quy ước dự án. |
| D-03 | Bảng `tax_categories` **giữ lại** (là đích FK của `products`, `invoice_details`, `order_items`; hóa đơn đã chốt không sửa được), thêm cột `industry_code`. Thuế suất tính thuế lấy từ `tax_industry_rates`; snapshot trên dòng hóa đơn chỉ để kiểm toán. |
| D-04 | Bảng `tax_declarations` cũ được **đổi tên** thành `legacy_tax_declarations` (không xóa dữ liệu), bảng mới lấy tên `tax_declarations`. Xóa module `tax_compliance` và `services/xml_exporter.py` là đề xuất, **chờ chủ dự án đồng ý** (mục 4.4). |
| D-05 | Doanh thu tách theo bộ ba (`industry_code`, `quarter`, `is_vat_reduced_20`). Làm tròn `ROUND_HALF_UP` một lần trên số lũy kế; số quý = hiệu hai lũy kế đã làm tròn. |
| D-06 | Quyền: thêm cờ `tax.view`. `tax.view`, `tax.manage` là **cờ quyền**: mặc định chỉ ADMIN có (BR-TAX-07), nhưng mọi người dùng được ADMIN cấp cờ (kể cả STAFF) đều dùng được. Gói: tính năng `TAX_EXPORT`, kiểm qua `app/services/entitlements.py::ensure_feature`; khi M12 có gói thì hàm này **fail-closed** (không có gói nghĩa là không có tính năng). `EXPIRED`: xem, preview, xuất được; mọi thao tác ghi bị `403 SUBSCRIPTION_READ_ONLY`. |
| D-07 | Hóa đơn điện tử **không chạm luồng bán**: worker nền quét hóa đơn `COMPLETED` và phiếu trả `COMPLETED` rồi tạo bản ghi `invoice_einvoices` cùng một dòng `einvoice_outbox` trong giao dịch riêng. POS không import M11, không gọi HTTP. |
| D-08 | `einvoice-mock` là service FastAPI riêng ở `einvoice-mock/` (gốc repo), container riêng, CSDL riêng SQLite trên volume riêng. Backend gọi qua `HttpEinvoiceProvider`; khóa chống trùng `Idempotency-Key` = `einvoice_outbox.id`. |
| D-09 | Trạng thái nghĩa vụ hóa đơn điện tử (`einvoice_status`, `einvoice_deadline`) được **tính khi đọc**, không lưu; chỉ lưu sự kiện đăng ký (`einvoice_provider_configs.registered_at`). |
| D-10 | Vòng đời tờ khai: `DRAFT` (tính lại được) → `FINALIZED` (khóa, so `inputs_hash`) → `SUBMITTED` (ghi nhận tay). Muốn sửa bản đã chốt thì tạo bản khai bổ sung (`amendment_no + 1`, `supersedes_id`). Mỗi kỳ có tối đa một `DRAFT`, ràng buộc bằng unique index từng phần. |

---

## 2. Cấu trúc module và quy tắc phụ thuộc

### 2.1. Cây thư mục

```
backend/app/
  db/models/tax.py            # TaxCategory (giữ, thêm industry_code) + TaxRuleSet, TaxIndustryRate,
                              # TaxRuleParameter, TaxReductionProgram, TaxProfile, TaxOpeningInventoryItem,
                              # TaxDeclaration (bảng mới), TaxDeclarationLine
  db/models/einvoice.py       # EinvoiceProviderConfig, InvoiceEinvoice, EinvoiceOutbox
  db/seeders/tax_categories.py# giữ tên hàm seed_tax_categories (thêm industry_code)
  db/seeders/tax_rules.py     # seed_tax_rule_sets(): nạp HKD_2026_V1 từ rules/hkd_2026_v1.py, idempotent
  services/entitlements.py    # ensure_feature(db, store_id, feature) – khung, M12 thay thân hàm
  modules/tax/
    __init__.py               # export tax_router
    rules/
      codes.py                # chỉ import lại từ engine.codes (engine không được import rules, quy tắc 2.2)
      hkd_2026_v1.py          # (S2) hằng số seed: RULE_SET_ID cố định, tỷ lệ, tham số, chương trình giảm,
                              #   source_ref, verification
      repository.py           # load_rule_set(db, on_date) -> engine.types.RuleSetIn ; current_rule_set_view()
    engine/                   # THUẦN: chỉ import decimal, dataclasses, datetime, typing, enum và chính engine.*
      codes.py                # StrEnum: IndustryCode, PitMethod, ProvisionalMode, PeriodType, DeclarationStatus,
                              #   EinvoiceObligation, ExpenseGroup, DocumentType, VatReductionStatus, ParamCode
      types.py                # dataclass vào/ra (mục 5)
      periods.py              # ranh giới quý/năm giờ VN -> (start_utc, end_utc), hạn nộp, quý của một ngày
      rounding.py             # round_half_up(Decimal) -> int (bản sao logic ledger.round_vnd)
      allocation.py           # phân bổ khoản trừ 1 tỷ (tham lam theo pit_rate giảm dần)
      vat.py  pit.py  settlement.py  warnings.py
      compute.py              # compute(); ENGINE_VERSION tăng mỗi khi đổi cách tính (bản sửa 3: "m11-engine/2")
    collector/
      revenue.py              # doanh thu theo bộ ba, bán và trả
      costs.py                # giá vốn [10a]
      expenses.py             # chi phí được trừ theo nhóm + danh sách bị loại kèm lý do
      digest.py               # băm nguồn (id hóa đơn, phiếu trả, chi phí) cho inputs_hash
      einvoice_source.py      # hóa đơn/phiếu trả cần tạo hóa đơn điện tử, hóa đơn thiếu
      books_source.py         # dữ liệu nguồn cho sổ S1a..S2e, BK-STK
      snapshot_check.py       # đếm dòng có vat/pit snapshot khác bảng luật
    service/
      profile.py              # GET/PUT hồ sơ năm, khóa phương pháp, FORCED_OVER_3B
      inputs.py               # ráp ProfileIn + RuleSetIn + InputsIn từ rules + collector
      summary.py              # tổng quan năm
      declarations.py         # preview, draft, finalize, amend, submitted, export
      obligations.py          # tính einvoice_status/deadline (D-09)
      errors.py               # mã lỗi M11
    einvoice/
      provider.py             # Protocol EinvoiceProvider + kiểu kết quả
      http_provider.py        # HttpEinvoiceProvider (httpx.AsyncClient)
      fake_provider.py        # InMemoryEinvoiceProvider cho test backend
      payload.py              # dựng thân request từ hóa đơn/phiếu trả
      scanner.py              # tạo invoice_einvoices + outbox (đọc qua collector.einvoice_source)
      worker.py               # run_einvoice_loop(), drain_outbox_once(), sync_pending_once()
      service.py              # retry, registration, list, missing, reconciliation
    books/
      registry.py  s1a.py  s2a.py  s2b.py  s2c.py  s2d.py  s2e.py  bk_stk.py  bk_htk.py  xlsx.py
    api/
      deps.py                 # TaxViewer, TaxManager, TaxFeature, WritableStore
      schemas.py              # pydantic snake_case; tiền là int trong JSON
      controller.py           # router prefix "/tax"
einvoice-mock/                # service riêng, mục 9.6
```

### 2.2. Quy tắc phụ thuộc (dev-backend phải giữ; có test kiểm)

1. `engine/*` không import `sqlalchemy`, `app.db`, `app.core`, `app.services`, hay `app.modules.*` ngoài `app.modules.tax.engine`. Test `tests/tax/engine/test_engine_purity.py` dùng `ast` duyệt import của các file engine. Test engine nằm dưới `tests/tax/engine/` và chạy không cần CSDL: `conftest` bỏ qua dựng CSDL khi **mọi** test được chọn đều nằm dưới thư mục này. Vì `ledger.py` import SQLAlchemy nên engine tự có `rounding.py`; một test ngoài engine khẳng định `round_half_up(x) == ledger.round_vnd(x)` trên bộ giá trị biên.
2. Chỉ `collector/*` được `select` trên bảng của M1, M2, M5, M8, M9 (`invoices`, `invoice_details`, `return_orders`, `return_order_details`, `expenses`, `expense_categories`, `accounts`, `account_transactions`, `stock_movements`, `products`, `tax_categories`), và chỉ để đọc. `einvoice/scanner.py` và `books/*` lấy dữ liệu nguồn qua collector.
3. M11 không ghi vào bảng của module khác. Ngoại lệ duy nhất là cập nhật 3 trường chứng từ của `expenses`, và việc này đi qua hàm công khai mới `app.modules.expenses.service.ExpenseService.set_tax_document(...)`.
4. Không module nào khác import `app.modules.tax`, trừ `app.server` (router, worker) và M13 (`ai/data_tools._current_tax_preview` gọi `tax.service.summary`). POS (M5) và đổi trả (M8) **không** biết đến M11.
5. Phân lớp: `api` → `service`/`einvoice.service`/`books` → `collector`/`rules`/`engine` → `db.models`.

```mermaid
graph TD
  subgraph M11["modules/tax"]
    API[api] --> SVC[service]
    API --> BOOKS[books]
    API --> EINS[einvoice.service]
    SVC --> ENG["engine (thuần)"]
    SVC --> COL[collector]
    SVC --> RUL[rules]
    SVC --> OBL[service.obligations]
    EINS --> SCN[einvoice.scanner / worker]
    SCN --> COL
    SCN --> PRV[einvoice.provider]
    BOOKS --> COL
    COL --> ENG
    RUL --> ENG
  end
  COL -. chỉ đọc .-> M5[("M5 invoices, invoice_details")]
  COL -. chỉ đọc .-> M8[("M8 return_orders, return_order_details")]
  COL -. chỉ đọc .-> M9[("M9 expenses, expense_categories")]
  COL -. chỉ đọc .-> M12[("M1/M2 accounts, account_transactions, stock_movements, products, tax_categories")]
  SVC --> EXP["expenses.service.set_tax_document"]
  SVC --> AUD["services.audit"]
  API --> ENT["services.entitlements.ensure_feature"]
  PRV -->|HTTP + Idempotency-Key| MOCK["einvoice-mock (container riêng)"]
  AI["M13 modules/ai"] --> SVC
  SRV["app.server lifespan"] --> SCN
```

Đồ thị không có chu trình: M5, M8, M9 không có mũi tên tới M11.

---

## 3. Lược đồ dữ liệu

Quy ước chung: mỗi bảng có `created_at TIMESTAMPTZ NOT NULL DEFAULT now()` và `updated_at TIMESTAMPTZ NOT NULL DEFAULT now()` (cập nhật ở ORM `onupdate`). Mã enum lưu `VARCHAR` kèm `CHECK` (giống `expenses`). Nhóm chi phí "Đ" mã hóa ASCII là `DD`, nhãn hiển thị "Đ".

### 3.1. Bảng luật (toàn hệ thống, không có `store_id`)

**`tax_rule_sets`**
| Cột | Kiểu | Ràng buộc |
|---|---|---|
| `id` | UUID | PK, UUIDv7 |
| `code` | VARCHAR(30) | NOT NULL, `uq_tax_rule_sets_code` |
| `effective_from` | DATE | NOT NULL |
| `effective_to` | DATE | NULL (bao gồm ngày này); `ck_tax_rule_sets_range`: NULL hoặc ≥ `effective_from` |
| `status` | VARCHAR(10) | NOT NULL, `IN ('DRAFT','ACTIVE','RETIRED')` |
| `return_period_mode` | VARCHAR(20) | NOT NULL DEFAULT `'RETURN_DATE'`, `IN ('RETURN_DATE','ORIGINAL_SALE_DATE')` (spec 3.3) |
| `note` | TEXT | NULL |

Cách chọn bộ luật: lấy bản `ACTIVE` có khoảng hiệu lực chứa **ngày cuối của kỳ** đang tính, rồi dùng chung cho mọi quý của phép lũy kế. Hiện chỉ có một bản, nên không cần exclusion constraint. Lỗi khi chọn:
- `GET /tax/rule-sets/current` không có bản nào khớp ngày → `404 TAX_RULE_SET_NOT_FOUND`.
- Có từ 2 bản `ACTIVE` chồng nhau (ở bất kỳ đường nào) → `500 TAX_RULE_SET_AMBIGUOUS`. Danh sách bản khớp chỉ ghi vào log, không trả cho client.
- Service nội bộ (tổng quan, tờ khai) không có bản nào khớp → `500 TAX_RULE_SET_MISSING` (lỗi cấu hình).

Bộ luật `HKD_2026_V1` có `id` cố định (hằng `RULE_SET_ID` trong `rules/hkd_2026_v1.py`). Migration 1 và seeder dùng cùng `id` này.

**`tax_industry_rates`**: PK (`rule_set_id`, `industry_code`); `rule_set_id` FK `tax_rule_sets` ON DELETE CASCADE.
| Cột | Kiểu | Ràng buộc |
|---|---|---|
| `industry_code` | VARCHAR(30) | `IN ('DISTRIBUTION','SERVICE_NO_MATERIAL','LEASING','MANUFACTURING','DIGITAL_CONTENT','OTHER')` |
| `name` | VARCHAR(255) | NOT NULL |
| `vat_rate` | NUMERIC(6,4) | NULL ("Chưa xác minh") |
| `pit_rate` | NUMERIC(6,4) | NOT NULL |
| `vat_source_ref`, `pit_source_ref` | VARCHAR(200) | `vat_source_ref` NULL được khi `vat_rate` NULL |
| `verification` | CHAR(1) | `IN ('N','U','S','D','A')` |
| `supported_v1` | BOOLEAN | NOT NULL DEFAULT false; `ck_…_supported`: `NOT supported_v1 OR vat_rate IS NOT NULL` |

**`tax_rule_parameters`** (thay `tax_threshold` của spec, mục 12.2): PK (`rule_set_id`, `code`).
| Cột | Kiểu | Ràng buộc |
|---|---|---|
| `code` | VARCHAR(40) | NOT NULL |
| `value` | NUMERIC(20,6) | NOT NULL |
| `unit` | VARCHAR(10) | `IN ('VND','RATE','DAYS')` |
| `source_ref` | VARCHAR(200) | NOT NULL |
| `verification` | CHAR(1) | như trên |

**`tax_reduction_programs`**: PK (`rule_set_id`, `code`).
| Cột | Kiểu | Ràng buộc |
|---|---|---|
| `code` | VARCHAR(30) | `IN ('PIT_REDUCTION_30','VAT_REDUCTION_20')` |
| `rate` | NUMERIC(6,4) | NOT NULL, (0,1) |
| `valid_from`, `valid_to` | DATE | NOT NULL, `valid_to ≥ valid_from` |
| `enabled_default` | BOOLEAN | NOT NULL |
| `conditions_json` | JSONB | NOT NULL DEFAULT `'{}'` |
| `source_ref`, `verification` | | như trên |

**Dữ liệu `HKD_2026_V1`** (`effective_from = 2026-01-01`, `effective_to = NULL`, `ACTIVE`, `RETURN_DATE`):

| Bảng | Mã | Giá trị | source_ref | ver |
|---|---|---|---|---|
| rates | DISTRIBUTION | vat 0.0100, pit 0.0050, `supported_v1 = true` | `L48 Điều 12.2.b1` / `L109 Điều 7.3` | N |
| rates | SERVICE_NO_MATERIAL | 0.0500 / 0.0200, false | `L48 Điều 12.2.b2` / `L109 Điều 7.3` | N |
| rates | LEASING | NULL / 0.0500, false | — / `L109 Điều 7.3` | N |
| rates | MANUFACTURING | 0.0300 / 0.0150, false | `L48 Điều 12.2.b3` / `L109 Điều 7.3` | N |
| rates | DIGITAL_CONTENT | NULL / 0.0500, false | — / `L109 Điều 7.3` | N |
| rates | OTHER | 0.0200 / 0.0100, false | `L48 Điều 12.2.b4` / `L109 Điều 7.3` | N |
| params | `EXEMPT_THRESHOLD` | 1 000 000 000 VND | `ND141 Điều 1; ND68 Điều 3, 4` | N |
| params | `PCT_METHOD_MAX` | 3 000 000 000 VND | `ND68 Điều 4.5` | N |
| params | `PIT_REDUCTION_MAX_REVENUE` | 10 000 000 000 VND | `ND398` | N |
| params | `PROFIT_PIT_RATE` | 0.15 RATE | `L109 Điều 7` | N |
| params | `SETTLEMENT_SMALL_EXEMPT` | 50 000 VND | `TT89 PL I mẫu 02/CNKD-TNCN-QTT [18]` | N |
| params | `NONCASH_PAYMENT_MIN` | 5 000 000 VND | `ND68 Điều 6` | N |
| params | `EINVOICE_REGISTER_DAYS` | 30 DAYS | `ND141 Điều 1 (khoản 5 Điều 8 ND68)` | N |
| params | `WARN_RATIO` | 0.8 RATE | `m11-spec mục 6` | A |
| programs | `PIT_REDUCTION_30` | 0.30, 2026-10-29..2027-12-31, bật mặc định, `{"applies_to_tax_years":[2026,2027],"max_revenue_param":"PIT_REDUCTION_MAX_REVENUE"}` | `ND398` | N |
| programs | `VAT_REDUCTION_20` | 0.20, 2025-07-01..2026-12-31, tắt mặc định, `{"line_flag":"vat_reduction_eligible","requires":"einvoice_issued_noted"}` | `ND174 Điều 1, 2` | N |

`PIT_REDUCTION_30`: `valid_from`/`valid_to` lưu đúng hiệu lực của ND398 (29/10/2026 đến 31/12/2027) để tra cứu. Engine **cố ý chỉ xét năm thuế** theo `conditions_json.applies_to_tax_years`, vì ND398 áp cho cả kỳ tính thuế 2026 và 2027, kể cả các quý trước ngày hiệu lực (được đề nghị giảm khi quyết toán).

### 3.2. Hồ sơ thuế theo năm

**`tax_profiles`**
| Cột | Kiểu | Ràng buộc |
|---|---|---|
| `id` | UUID | PK |
| `store_id` | UUID | FK `stores`, NOT NULL |
| `tax_year` | SMALLINT | NOT NULL, `BETWEEN 2026 AND 2100`; `uq_tax_profiles_store_year (store_id, tax_year)` |
| `pit_method` | VARCHAR(20) | NOT NULL DEFAULT `'REVENUE_PERCENT'`, `IN ('REVENUE_PERCENT','PROFIT_BASED')` |
| `method_locked_until_year` | SMALLINT | NULL; `ck`: `pit_method <> 'PROFIT_BASED' OR method_locked_until_year IS NOT NULL` |
| `method_source` | VARCHAR(20) | NOT NULL DEFAULT `'CHOSEN'`, `IN ('CHOSEN','FORCED_OVER_3B')` |
| `prior_year_revenue` | NUMERIC(20,0) | NULL, ≥ 0 |
| `business_start_date` | DATE | NULL |
| `location_code` | VARCHAR(20) | NULL |
| `provisional_mode` | VARCHAR(30) | NOT NULL DEFAULT `'INDUSTRY_RATE_ON_REVENUE'`, `IN ('INDUSTRY_RATE_ON_REVENUE','PROFIT_RATE_ON_REVENUE','NONE')` |
| `vat_reduction_enabled` | BOOLEAN | NOT NULL DEFAULT false |
| `pit_reduction_enabled` | BOOLEAN | NOT NULL DEFAULT true |
| `updated_by` | UUID | FK `users`, NULL |

Index: chỉ dùng `uq_tax_profiles_store_year`. Các cột của spec **không** lưu: `tax_code` (đã có `stores.tax_code`), `is_new_business` (suy từ `business_start_date`), `einvoice_status`, `einvoice_deadline`, `einvoice_registered_at` (theo D-09, tính khi đọc; sự kiện đăng ký lưu ở `einvoice_provider_configs`).

Quy tắc service khi lưu:
- **Doanh thu năm trước** = `max(doanh thu năm Y−1 tính từ dữ liệu hệ thống, prior_year_revenue nhập tay)` khi có cả hai; có một trong hai thì dùng số đó. Quy tắc này thay quy tắc cũ "dữ liệu hệ thống thắng".
- **Ép theo lợi nhuận:** doanh thu năm trước > `PCT_METHOD_MAX` thì năm Y luôn là `PROFIT_BASED`, và `method_locked_until_year = max(Y, khóa hiện có)`. `method_source = FORCED_OVER_3B`, trừ một trường hợp: hồ sơ đã là `CHOSEN` `PROFIT_BASED` và khóa của nó phủ năm Y thì giữ `CHOSEN`. Vì doanh thu > 3 tỷ nằm ngoài phạm vi, tờ khai năm Y sẽ bị chặn.
- **Khóa 2 năm** chỉ áp cho `method_source = CHOSEN`. Chọn `PROFIT_BASED` lần đầu đặt `method_locked_until_year = Y + 1`. Năm Y có hồ sơ năm Y−1 là `CHOSEN` `PROFIT_BASED` với `method_locked_until_year ≥ Y`: bắt buộc `PROFIT_BASED`, gửi `REVENUE_PERCENT` → `422 TAX_METHOD_LOCKED`. Hồ sơ `FORCED_OVER_3B` không bị khóa: nếu dữ liệu năm trước được sửa xuống ≤ 3 tỷ thì gỡ được.
- `PUT` `PROFIT_BASED` cho năm Y mà hồ sơ năm Y+1 đã lưu đang theo `REVENUE_PERCENT` (khóa mới sẽ phủ Y+1) → `422 TAX_METHOD_LOCKED`.
- `GET` hồ sơ và `GET /tax/summary` phát cảnh báo `METHOD_CONFLICT` (WARNING) khi phương pháp của hồ sơ đã lưu khác phương pháp bắt buộc tính lại tại thời điểm đọc (ví dụ dữ liệu năm trước vừa thay đổi).
- `PUT` là **thay toàn bộ**: trường vắng trong thân request được đưa về mặc định. Android phải gửi đủ mọi trường.
- `GET` năm chưa có hồ sơ: trả bản mặc định với `exists = false`, không ghi. Tạo tờ khai khi chưa có hồ sơ → `422 TAX_PROFILE_REQUIRED`.

**`tax_opening_inventory_items`**
| Cột | Kiểu | Ràng buộc |
|---|---|---|
| `id` | UUID | PK |
| `store_id` | UUID | FK, NOT NULL |
| `as_of_date` | DATE | NOT NULL |
| `item_name` | VARCHAR(255) | NOT NULL |
| `unit` | VARCHAR(50) | NULL |
| `quantity` | NUMERIC(18,3) | NOT NULL, > 0 |
| `unit_value` | NUMERIC(20,0) | NOT NULL, ≥ 0 |
| `type` | VARCHAR(10) | `IN ('INVENTORY','MACHINE')` |
Index: `ix_tax_opening_inventory_store_date (store_id, as_of_date)`. Đây là bản chụp của biểu mẫu đã nộp (01/BK-HTK) nên được phép lưu. API `GET` trả bản đã lưu, nếu chưa có thì gợi ý dòng `INVENTORY` tính từ sổ kho; `PUT` thay toàn bộ danh sách.

### 3.3. Tờ khai

**`tax_declarations`** (bảng mới; bảng cũ cùng tên đã đổi tên, mục 4)
| Cột | Kiểu | Ràng buộc |
|---|---|---|
| `id` | UUID | PK, máy chủ sinh |
| `store_id` | UUID | FK `stores`, NOT NULL |
| `tax_year` | SMALLINT | NOT NULL |
| `period_type` | VARCHAR(20) | `IN ('QUARTER','ANNUAL_NOTICE','ANNUAL_SETTLEMENT')` |
| `period_no` | SMALLINT | `ck_tax_declarations_period`: (`QUARTER` và 1..4) hoặc (khác `QUARTER` và = 0) |
| `form_code` | VARCHAR(30) | NOT NULL (`01/CNKD`, `01/TKN-CNKD`, `02/CNKD-TNCN-QTT`; lưu bản chụp vì mẫu đổi theo thông tư) |
| `amendment_no` | SMALLINT | NOT NULL DEFAULT 0, ≥ 0 |
| `supersedes_id` | UUID | FK `tax_declarations(id)` NULL; `ck`: `(amendment_no = 0) = (supersedes_id IS NULL)` |
| `status` | VARCHAR(12) | NOT NULL DEFAULT `'DRAFT'`, `IN ('DRAFT','FINALIZED','SUBMITTED')` |
| `due_date` | DATE | NOT NULL |
| `finalized_at` | TIMESTAMPTZ | `ck`: `(status = 'DRAFT') = (finalized_at IS NULL)` |
| `submitted_at` | TIMESTAMPTZ | `ck`: `(status = 'SUBMITTED') = (submitted_at IS NOT NULL)` |
| `submission_ref` | VARCHAR(100) | NULL |
| `rule_set_id` | UUID | FK `tax_rule_sets`, NOT NULL |
| `engine_version` | VARCHAR(30) | NOT NULL |
| `inputs_hash` | CHAR(64) | NOT NULL |
| `result_json` | JSONB | NOT NULL (toàn bộ `TaxResult`, `provisional_mode`, cảnh báo, đầu vào tay) |
| `revenue_total`, `vat_payable`, `pit_payable`, `pit_reduction_amount` | NUMERIC(20,0) | NOT NULL DEFAULT 0 (`vat_payable` có thể âm) |
| `deductible_total`, `pit_provisional_suggested`, `pit_provisional_paid`, `pit_overpaid` | NUMERIC(20,0) | NULL (chỉ có ở loại tờ khai tương ứng) |
| `created_by` | UUID | FK `users`, NOT NULL |

Ràng buộc và index:
- `uq_tax_declarations_period_amendment (store_id, tax_year, period_type, period_no, amendment_no)`: theo spec, đồng thời phục vụ truy vấn danh sách theo (`store_id`, `tax_year`).
- `uq_tax_declarations_one_draft (store_id, tax_year, period_type, period_no) WHERE status = 'DRAFT'`: mỗi kỳ có tối đa một bản nháp.

Ý nghĩa các cột tổng:

| Loại | `revenue_total` | `vat_payable` | `pit_payable` | Khác |
|---|---|---|---|---|
| QUARTER | doanh thu ròng của quý | VAT quý | `REVENUE_PERCENT`: TNCN quý sau giảm. `PROFIT_BASED`: tạm nộp gợi ý của quý sau giảm (cũng ghi vào `pit_provisional_suggested`) | `pit_reduction_amount` = phần giảm của quý |
| ANNUAL_NOTICE | doanh thu năm | 0 | 0 | chỉ áp dụng khi R(năm) ≤ ngưỡng |
| ANNUAL_SETTLEMENT | [09] | 0 | [19] | `deductible_total` = [10], `pit_reduction_amount` = [13a], `pit_provisional_paid` = [15] (người dùng nhập), `pit_overpaid` = [20] |

Hạn nộp (`engine.periods.due_date`): quý → ngày cuối tháng đầu của quý sau; `ANNUAL_NOTICE` → 31/01 năm sau; `ANNUAL_SETTLEMENT` → 31/03 năm sau (R9). Không lùi theo ngày nghỉ [A].

**`tax_declaration_lines`** (bảng con, không có `store_id`; cùng cách với `invoice_details`)
| Cột | Kiểu | Ràng buộc |
|---|---|---|
| `id` | UUID | PK |
| `declaration_id` | UUID | FK ON DELETE CASCADE, NOT NULL |
| `line_kind` | VARCHAR(15) | `IN ('INDUSTRY','EXPENSE_GROUP')` |
| `industry_code` | VARCHAR(30) | NULL |
| `is_vat_reduced_20` | BOOLEAN | NOT NULL DEFAULT false |
| `revenue_cum`, `revenue_period`, `vat_cum`, `vat_period`, `pit_taxable_revenue`, `pit_cum`, `pit_period` | NUMERIC(20,0) | NULL |
| `expense_group` | VARCHAR(4) | NULL, `IN ('A','B','C','D','DD','E')` |
| `expense_amount` | NUMERIC(20,0) | NULL |
`ck_tax_declaration_lines_kind`: dòng `INDUSTRY` có `industry_code`, không có `expense_group`; dòng `EXPENSE_GROUP` có `expense_group` và `expense_amount`, không có `industry_code`. Unique từng phần: `(declaration_id, industry_code, is_vat_reduced_20) WHERE line_kind='INDUSTRY'` và `(declaration_id, expense_group) WHERE line_kind='EXPENSE_GROUP'`. Số trên từng dòng được làm tròn riêng nên tổng các dòng có thể lệch ±1 đồng so với cột tổng; **cột tổng của `tax_declarations` là số chính thức** (ghi chú này phải có trong file xuất).

### 3.4. Hóa đơn điện tử

**`einvoice_provider_configs`** (mỗi cửa hàng một dòng)
| Cột | Kiểu | Ràng buộc |
|---|---|---|
| `store_id` | UUID | PK, FK `stores` |
| `provider_code` | VARCHAR(20) | NOT NULL DEFAULT `'MOCK'`, `IN ('MOCK')` |
| `config_json` | JSONB | NOT NULL DEFAULT `'{}'` (ký hiệu, mẫu số; **không chứa bí mật**) |
| `registration_status` | VARCHAR(10) | NOT NULL DEFAULT `'NONE'`, `IN ('NONE','ACCEPTED','REJECTED')` |
| `registered_at` | TIMESTAMPTZ | `ck`: `(registration_status = 'ACCEPTED') = (registered_at IS NOT NULL)` |
| `registration_ref` | VARCHAR(100) | NULL |

**`invoice_einvoices`** (mở rộng "1–1 với Invoice" của spec để chứa cả hóa đơn điều chỉnh, mục 12.2)
| Cột | Kiểu | Ràng buộc |
|---|---|---|
| `id` | UUID | PK |
| `store_id` | UUID | FK, NOT NULL |
| `invoice_id` | UUID | FK `invoices`, NOT NULL |
| `kind` | VARCHAR(12) | `IN ('ORIGINAL','ADJUSTMENT','REPLACEMENT')` |
| `return_order_id` | UUID | FK `return_orders` NULL; `ck`: `(kind = 'ADJUSTMENT') = (return_order_id IS NOT NULL)` |
| `original_id` | UUID | FK `invoice_einvoices` NULL; `ck`: `(kind = 'ORIGINAL') = (original_id IS NULL)` |
| `status` | VARCHAR(12) | NOT NULL DEFAULT `'PENDING'`, `IN ('PENDING','ISSUED','FAILED','CANCELLED')` |
| `amount_total` | NUMERIC(20,0) | NOT NULL (âm với `ADJUSTMENT`) |
| `vat_reduction_noted` | BOOLEAN | NOT NULL DEFAULT false |
| `series` | VARCHAR(20) | NULL |
| `number` | INTEGER | NULL |
| `tax_authority_code` | VARCHAR(100) | NULL |
| `provider_ref` | VARCHAR(100) | NULL |
| `issued_at` | TIMESTAMPTZ | `ck_…_issued`: `status <> 'ISSUED' OR (issued_at, provider_ref, tax_authority_code IS NOT NULL)` |
| `error_code` | VARCHAR(50) | NULL |
| `error_message` | TEXT | NULL |
| `first_failed_at` | TIMESTAMPTZ | NULL (thời điểm sự cố, làm chứng từ theo ND254 Điều 14) |
Index: `uq_invoice_einvoices_original (invoice_id) WHERE kind='ORIGINAL'`; `uq_invoice_einvoices_adjustment (return_order_id) WHERE kind='ADJUSTMENT'`; `uq_invoice_einvoices_provider_ref (provider_ref) WHERE provider_ref IS NOT NULL`; `ix_invoice_einvoices_store_status (store_id, status, created_at)` cho danh sách và màn "chờ/lỗi".

Bản gốc giữ `ISSUED` khi có hàng trả lại. Trạng thái "cần điều chỉnh" (`NEEDS_ADJUSTMENT` của spec) **suy ra** được: có dòng `ADJUSTMENT` chưa `ISSUED`. API trả trường tính `needs_adjustment`, không lưu cột này.

**`einvoice_outbox`**
| Cột | Kiểu | Ràng buộc |
|---|---|---|
| `id` | UUID | PK, đồng thời là `Idempotency-Key` gửi provider |
| `store_id` | UUID | FK, NOT NULL |
| `einvoice_id` | UUID | FK `invoice_einvoices`, NOT NULL |
| `operation` | VARCHAR(15) | `IN ('ISSUE','ADJUST','REPLACE','ERROR_NOTICE')` |
| `payload` | JSONB | NOT NULL (thân request, dựng lúc xếp hàng) |
| `state` | VARCHAR(10) | NOT NULL DEFAULT `'PENDING'`, `IN ('PENDING','SENDING','DONE','DEAD')` |
| `attempt` | INTEGER | NOT NULL DEFAULT 0 |
| `next_attempt_at` | TIMESTAMPTZ | NOT NULL |
| `locked_until` | TIMESTAMPTZ | NULL |
| `last_error` | TEXT | NULL |
Index: `ix_einvoice_outbox_due (next_attempt_at) WHERE state IN ('PENDING','SENDING')`; `uq_einvoice_outbox_live (einvoice_id) WHERE state IN ('PENDING','SENDING')`, để mỗi chứng từ chỉ có một thao tác đang chạy. Số lần thử và lịch thử lại chỉ nằm ở outbox (spec đặt `attempt_count`, `next_retry_at` ở `invoice_einvoice`, xem 12.2); API đọc kèm từ dòng outbox đang chạy.

### 3.5. Cột thêm vào bảng hiện có

| Bảng | Cột | Kiểu | Ràng buộc | Bản ghi cũ |
|---|---|---|---|---|
| `expenses` | `document_type` | VARCHAR(10) | NOT NULL DEFAULT `'NONE'`, `ck_expenses_document_type IN ('HOA_DON','BANG_KE','NONE')` | `NONE` (không được trừ) |
| `expenses` | `document_ref` | VARCHAR(100) | NULL; `ck_expenses_document_ref`: `document_type <> 'HOA_DON' OR document_ref IS NOT NULL` | NULL |
| `expenses` | `pit_expense_group` | VARCHAR(4) | NOT NULL DEFAULT `'NONE'`, `IN ('A','B','C','D','DD','E','NONE')` | `NONE` |
| `products` | `vat_reduction_status` | VARCHAR(12) | NOT NULL DEFAULT `'UNREVIEWED'`, `IN ('ELIGIBLE','EXCLUDED','UNREVIEWED')` | `UNREVIEWED` |
| `invoice_details` | `vat_reduction_eligible` | BOOLEAN | NOT NULL DEFAULT false | false (đúng với lịch sử: chưa hóa đơn nào ghi giảm) |
| `tax_categories` | `industry_code` | VARCHAR(30) | NOT NULL sau khi backfill | ánh xạ ở mục 4.2 |

- `invoice_details.vat_reduction_eligible` là bản chụp lúc bán (M5 `checkout._add_lines` gán `product.vat_reduction_status == 'ELIGIBLE'`). Không đổi trường tiền nào nên không vi phạm I-14. M5 không import M11.
- Chi phí: phiếu `OTHER_INCOME` phải giữ `NONE` ở cả hai cột. `type` suy từ danh mục nên không viết được `CHECK`; service M9 kiểm. Giá trị chứng từ sai, hoặc phiếu `OTHER_INCOME` có chứng từ hay nhóm, đều trả `400 VALIDATION_FAILED` (thống nhất với M9), không phải 422.
- Điều kiện "từ 5 triệu phải thanh toán không dùng tiền mặt" suy từ `accounts.account_type` của `expenses.account_id` (`CASH` là tiền mặt), không thêm cột. **Giới hạn đã biết:** ngưỡng 5 triệu xét theo **từng phiếu**, nên một hóa đơn được chia thành nhiều phiếu tiền mặt nhỏ vẫn được trừ. "Không tiền mặt" chỉ suy từ loại tài khoản của phiếu, không kiểm chứng từ thanh toán.
- **Nguy cơ trừ hai lần:** nhóm A của M9 và giá vốn hàng bán cùng cộng vào [10a]. Nếu hàng hóa được ghi bằng phiếu chi nhóm A thay vì phiếu nhập kho, khoản đó có thể bị trừ hai lần. Câu hỏi mở Q-I.
- Không thêm index: collector dùng `ix_invoices_store_completed`, `ix_return_orders_store_time`, `ix_expenses_store_time` đã có.

---

## 4. Kế hoạch migration, seeder, dọn module cũ

### 4.1. Chuỗi revision

| Thứ tự | File | `down_revision` | Nội dung | Lát cắt |
|---|---|---|---|---|
| 1 | `m7c9e1a3b5d7_m11_tax_rules.py` | `b9d1f3a5c7e2` | Tạo 4 bảng luật; chèn dữ liệu `HKD_2026_V1` (giá trị viết thẳng trong migration, không import mã ứng dụng); `tax_categories.industry_code`: thêm NULL → backfill → NOT NULL; `UPDATE tax_categories SET rule_version = 'HKD_2026_V1'` cho 4 mã cũ (thuế suất giữ nguyên vì đã trùng bảng luật) | S2 |
| 2 | `n8d0f2b4c6e8_m11_source_columns.py` | `m7c9e1a3b5d7` | 3 cột `expenses`, `products.vat_reduction_status`, `invoice_details.vat_reduction_eligible` (đều `NOT NULL DEFAULT`, PG16 chỉ đổi metadata, không viết lại bảng) | S3 |
| 3 | `o9e1a3c5d7f9_m11_profiles_declarations_einvoice.py` | `n8d0f2b4c6e8` | Đổi tên bảng cũ (4.3); tạo `tax_profiles`, `tax_opening_inventory_items`, `tax_declarations`, `tax_declaration_lines`, `einvoice_provider_configs`, `invoice_einvoices`, `einvoice_outbox` | S4 |

Bảng hóa đơn điện tử tạo sớm ở migration 3 (khi chưa có lát einvoice) vì `collector.revenue` cần `LEFT JOIN invoice_einvoices` để tính `is_vat_reduced_20`.

Downgrade: mỗi file xóa đúng những gì nó tạo. Migration 1 xóa cột `industry_code` và trả `rule_version` về `'TT40/2021/TT-BTC'`. Migration 3 xóa bảng mới trước, rồi đổi tên `legacy_tax_declarations` về tên cũ.

Quy trình chạy (bắt buộc trước khi merge): `pg_dump` CSDL dev → khôi phục ra bản sao → `alembic upgrade head` → chạy bộ test → `alembic downgrade -3` → `alembic upgrade head`. So lược đồ sau upgrade với `Base.metadata.create_all` của các bảng M11 (tên index, check, partial index), làm tay giống M9 5.4. Trước khi chạy trên môi trường thật phải sao lưu đầy đủ; đường quay lại là downgrade, hoặc khôi phục bản sao lưu.

### 4.2. `tax_categories` và seeder 4 nhóm cũ

Bối cảnh từ mã: `products.tax_category_code`, `invoice_details.tax_category_code` (hóa đơn đã chốt không sửa được) và `order_items.tax_category_id` đều là FK tới `tax_categories.id`. Test M2 dùng `DISTRIBUTION_GOODS`, `SERVICES_CONSTRUCTION` (`tests/products/test_products.py:136-139`) và kỳ vọng mã lạ `NOPE` bị từ chối. Vì vậy **không xóa** 4 dòng. "Không giữ 4 nhóm cũ" của spec được hiểu như sau: 4 nhóm cũ **không còn là nguồn thuế suất**; thuế suất lấy từ `tax_industry_rates`, còn `tax_categories` chỉ là phân loại sản phẩm, ánh xạ sang ngành:

| `tax_categories.id` | `industry_code` |
|---|---|
| `DISTRIBUTION_GOODS` | `DISTRIBUTION` |
| `SERVICES_CONSTRUCTION` | `SERVICE_NO_MATERIAL` |
| `MANUFACTURING_TRANSPORT` | `MANUFACTURING` |
| `OTHER_ACTIVITIES` | `OTHER` |
| mã khác (nếu có) | `OTHER` |

Seeder và test:
- Giữ nguyên tên và chữ ký `seed_tax_categories(session)`, vì `tests/conftest.py:9,25`, `server.py` lifespan và `seed_data.py` đang gọi. Hàm chỉ thêm khóa `industry_code` vào dữ liệu và vẫn chỉ chèn khi thiếu.
- Thêm `seed_tax_rule_sets(session)` trong `app/db/seeders/tax_rules.py`: nạp `HKD_2026_V1` từ `modules/tax/rules/hkd_2026_v1.py` nếu chưa có `code` đó. Gọi hàm này **ở `conftest.initialize_db`** (thêm 2 dòng), vì test dựng lược đồ bằng `create_all` chứ không chạy migration. **Không** gọi ở `server.py`: môi trường thật nhận dữ liệu từ migration 1.
- Dữ liệu luật cố ý nằm **ở hai nơi**: migration 1 (giá trị viết thẳng, đóng băng) và `rules/hkd_2026_v1.py` (cho seeder). Cả hai dùng cùng `RULE_SET_ID`. Test so khớp khẳng định hằng số seed khớp bảng 3.1 và khớp dữ liệu migration (giá trị, `source_ref`, `verification`, `id`). Rủi ro hai nơi lệch nhau được ghi ở 13.2.
- Không đổi hành vi M2 (vẫn chọn được 4 mã), nên không test M2 nào hỏng. Dòng doanh thu thuộc ngành `supported_v1 = false` sinh cảnh báo `UNSUPPORTED_INDUSTRY` (mức BLOCKING, mục 5.4), kèm danh sách sản phẩm cần đổi nhóm (xem câu hỏi Q-A).

### 4.3. Bảng `tax_declarations` cũ

Migration 3, trước khi tạo bảng mới:
1. `ALTER TABLE tax_declarations RENAME TO legacy_tax_declarations;`
2. Đổi tên mọi constraint của bảng này (lấy từ `pg_constraint` theo `conrelid`: `tax_declarations_pkey`, các FK `*_store_id_fkey`, `*_created_by_fkey`) và mọi index (lấy từ `pg_indexes` theo `tablename`: `ix_tax_declarations_period`, `ix_tax_declarations_created_by`, `ix_tax_declarations_store_id`, `ix_tax_declarations_status`…), thêm tiền tố `legacy_`. Phải làm bằng khối `DO $$ … $$` duyệt catalog, không viết cứng tên, vì môi trường cũ có thể thiếu một vài index (xem `ccfd1969b614` có dùng `idx_exists`). Nếu không đổi tên, PK `tax_declarations_pkey` của bảng mới sẽ trùng tên.
3. ORM: xóa class `TaxDeclaration` cũ cùng `Store.tax_declarations`, `User.tax_declarations`. Class mới cũng tên `TaxDeclaration`, không có `back_populates` sang `Store`/`User`. Bảng `legacy_tax_declarations` không có model và được xóa ở đợt dọn bảng `orders` cũ (ngoài M11).

### 4.4. Dọn module cũ (đề xuất, **chờ chủ dự án đồng ý**; tách khỏi S2)

Route cũ đã được gỡ khỏi server (S0). Việc xóa mã dưới đây chỉ làm khi chủ dự án đồng ý; trong lúc chờ, module cũ vẫn nằm trong repo nhưng không được mount.
- Chuyển `TaxCategoryResponse` từ `tax_compliance/schemas.py` vào `app/modules/products/schemas.py` (`products/schemas.py:11` đang import), để products không phụ thuộc tax.
- Xóa `app/modules/tax_compliance/`, `app/services/xml_exporter.py`, export `generate_form_01_cnkd_xml` trong `app/services/__init__.py`, import `TaxDeclaration` cũ trong `app/db/__init__.py` và `app/db/models/__init__.py`.
- Sửa `tests/tax_compliance/test_legacy_tax_routes_closed.py`: các đường thuần cũ (`/tax/categories`, `/tax/calculate`, `/tax/declarations/{id}/xml`) vẫn phải trả 404; còn `GET`/`POST /tax/declarations` từ nay là route M11, gọi không có token trả **401**. Chuyển 2 tham số này sang test riêng `test_tax_routes_require_auth`.

---

## 5. Hợp đồng engine và 4 ca vàng

### 5.1. Kiểu dữ liệu (`engine/types.py`, `@dataclass(frozen=True, slots=True)`)

```python
Money = Decimal          # số đồng, có thể có phần lẻ ở đầu vào (giá vốn × số lượng lẻ)

class Severity(StrEnum): INFO="INFO"; WARNING="WARNING"; CRITICAL="CRITICAL"; BLOCKING="BLOCKING"

@dataclass(frozen=True, slots=True)
class IndustryRateIn:
    industry_code: str; vat_rate: Decimal | None; pit_rate: Decimal; supported_v1: bool

@dataclass(frozen=True, slots=True)
class ReductionIn:
    code: str; rate: Decimal; valid_from: date; valid_to: date

@dataclass(frozen=True, slots=True)
class RuleSetIn:
    code: str
    rates: Mapping[str, IndustryRateIn]
    params: Mapping[str, Decimal]            # EXEMPT_THRESHOLD, PCT_METHOD_MAX, PROFIT_PIT_RATE, ...
    reductions: Mapping[str, ReductionIn]    # PIT_REDUCTION_30, VAT_REDUCTION_20

@dataclass(frozen=True, slots=True)
class ProfileIn:
    tax_year: int
    pit_method: str                          # REVENUE_PERCENT | PROFIT_BASED
    provisional_mode: str                    # INDUSTRY_RATE_ON_REVENUE | PROFIT_RATE_ON_REVENUE | NONE
    vat_reduction_enabled: bool
    pit_reduction_enabled: bool

@dataclass(frozen=True, slots=True)
class RevenueBucket:                         # doanh thu RÒNG phát sinh trong quý (bán − trả), có thể âm
    industry_code: str; quarter: int; is_vat_reduced_20: bool; revenue: Money

@dataclass(frozen=True, slots=True)
class SettlementIn:
    cogs: Money                              # [10a] phần giá vốn (đã trừ giá vốn hàng trả)
    expense_groups: Mapping[str, Money]      # A, B, C, D, DD, E – chỉ khoản đủ điều kiện
    pit_provisional_paid: Money | None       # [15] người dùng nhập; None -> không tính được [17..20]
    disaster_reduction: Money = Decimal(0)   # [16]

@dataclass(frozen=True, slots=True)
class InputsIn:
    through_quarter: int                     # 1..4, quý cuối cùng được tính
    revenue: tuple[RevenueBucket, ...]
    settlement: SettlementIn | None          # chỉ truyền khi tính quyết toán năm

@dataclass(frozen=True, slots=True)
class TaxWarning:
    code: str; severity: Severity; quarter: int | None; params: Mapping[str, str]

@dataclass(frozen=True, slots=True)
class IndustryLineOut:
    industry_code: str; is_vat_reduced_20: bool
    revenue_cum: int; revenue_period: int; vat_cum: int; vat_period: int
    pit_taxable_revenue: int; pit_cum: int; pit_period: int

@dataclass(frozen=True, slots=True)
class QuarterOut:
    quarter: int
    computed: bool                           # False chỉ khi quý thuộc đoạn vượt PCT_METHOD_MAX (bước 7); khi đó số thuế = None
    excluded_industries: tuple[str, ...]     # ngành không hỗ trợ có doanh thu đến quý này (bước 8); rỗng nếu không có
    # partial = bool(excluded_industries): thuế của quý chỉ gồm các ngành được hỗ trợ
    revenue_cum: int; revenue_period: int
    vat_cum: int | None; vat_period: int | None
    pit_cum: int | None; pit_period: int | None                         # trước giảm 30% (REVENUE_PERCENT)
    pit_after_reduction_cum: int | None; pit_after_reduction_period: int | None
    provisional_cum: int | None; provisional_period: int | None         # PROFIT_BASED, trước giảm
    provisional_after_reduction_cum: int | None; provisional_after_reduction_period: int | None
    lines: tuple[IndustryLineOut, ...]

@dataclass(frozen=True, slots=True)
class SettlementOut:                         # số dòng theo mẫu 02/CNKD-TNCN-QTT
    l09: int; l10: int; l10_groups: Mapping[str, int]; l11: int; l12: Decimal; l13: int; l13a: int
    l14: int; l15: int | None; l16: int; l17: int | None; l18: int | None; l19: int | None; l20: int | None

@dataclass(frozen=True, slots=True)
class TaxResult:
    engine_version: str
    rule_set_code: str
    quarters: tuple[QuarterOut, ...]         # Q1..through_quarter
    settlement: SettlementOut | None
    warnings: tuple[TaxWarning, ...]
    blocked: bool                            # có BLOCKING -> service không cho finalize
```

Chữ ký hàm:

```python
def compute(profile: ProfileIn, rules: RuleSetIn, inputs: InputsIn) -> TaxResult
```

Hàm thuần và tất định: không đọc giờ hệ thống, không I/O. Chỉ ném `ValueError` khi đầu vào sai: quý ngoài 1..`through_quarter`; `through_quarter` ngoài 1..4; ngành không có trong `rules.rates`; có `settlement` mà `pit_method = REVENUE_PERCENT`; giá trị âm ở `pit_provisional_paid`, `disaster_reduction` hoặc ở `expense_groups`; mã nhóm chi phí ngoài `A, B, C, D, DD, E`. `cogs` âm (giá vốn ròng âm) thì **được phép**, kèm cảnh báo `NEGATIVE_NET_COGS`. Lỗi nghiệp vụ được báo bằng `TaxWarning`. Dùng `decimal.localcontext(prec=40)`. Kết quả ra là `int` (riêng `l12` là `Decimal`).

### 5.2. Thuật toán (từng bước)

Ký hiệu: `T = params['EXEMPT_THRESHOLD']`, `M = params['PCT_METHOD_MAX']`; `Rev_cum(g, f, q)` là tổng `revenue` của các bucket có `industry_code = g`, `is_vat_reduced_20 = f`, quý ≤ q; `R(q) = Σ_{g,f} Rev_cum`.

1. Hệ số VAT của bucket: `vat_rate[g] × (1 − r20)` nếu `f = True` **và** `profile.vat_reduction_enabled` **và** chương trình `VAT_REDUCTION_20` có `valid_from ≤ ngày đầu quý` và `ngày cuối quý ≤ valid_to`. Ở đây "quý" là **quý của chính bucket đó** (`bucket.quarter`), không phải quý đang tính lũy kế. Vì vậy doanh thu Q4/2026 đã được giảm vẫn giữ mức giảm khi lũy kế sang quý khác. Các trường hợp còn lại dùng `vat_rate[g]`. Bucket có `f = True` mà không được giảm sinh cảnh báo `VAT_REDUCTION_NOT_APPLIED` (INFO).
2. `VAT_cum(q) = 0` nếu `R(q) ≤ T`; ngược lại `round_half_up(Σ hệ số × Rev_cum(g,f,q))`. `VAT_period(q) = VAT_cum(q) − VAT_cum(q−1)` với `VAT_cum(0) = 0`.
3. `REVENUE_PERCENT`: nếu `R(q) ≤ T` thì `PIT_exact = 0`; ngược lại phân bổ `D = min(T, R(q))` cho từng ngành theo `pit_rate` giảm dần (`allocation.py`; khi bằng nhau thì xét `industry_code` theo thứ tự chữ cái để tất định), rồi `PIT_exact = Σ pit_rate[g] × max(0, Rev_cum(g,q) − Deduct(g))`. `PIT_cum = round_half_up(PIT_exact)`.
4. Giảm 30% áp khi đồng thời: `profile.pit_reduction_enabled`, `tax_year` có trong `conditions_json.applies_to_tax_years` của `PIT_REDUCTION_30` (chỉ xét năm thuế, không xét ngày; xem 3.1), và `R(q) ≤ PIT_REDUCTION_MAX_REVENUE`. Khi áp, theo đúng spec 3.7: `PIT_after_cum = round_half_up(PIT_cum × (1 − 0.30))`, trong đó `PIT_cum` là số lũy kế **đã làm tròn**. Khi không áp thì `PIT_after_cum = PIT_cum`. Phần giảm lũy kế = `PIT_cum − PIT_after_cum`. Số quý của từng đại lượng = hiệu hai lũy kế.
5. `PROFIT_BASED`, phần tạm nộp: theo `provisional_mode`. `INDUSTRY_RATE_ON_REVENUE`: `Prov_exact = 0` nếu `R(q) ≤ T`, ngược lại `Σ pit_rate[g] × Rev_cum(g,q)` (không trừ 1 tỷ). `PROFIT_RATE_ON_REVENUE`: dùng `PROFIT_PIT_RATE` thay cho `pit_rate[g]`. `NONE`: mọi số tạm nộp là `None`. Làm tròn và giảm 30% như bước 4. Khi mode khác `NONE`, kèm cảnh báo `PROVISIONAL_IS_SUGGESTION` (INFO, văn bản cố định của spec 3.6.1). Mode `NONE` không phát cảnh báo này.
6. Quyết toán (khi `inputs.settlement` khác None; truyền `settlement` với `REVENUE_PERCENT` → `ValueError`):
   `l09 = round(R(4))`; `l10_groups['A'] = round(cogs + expense_groups['A'])`, các nhóm khác = `round(expense_groups[x])`; `l10 = Σ l10_groups`; `l11 = l09 − l10`; `l12 = PROFIT_PIT_RATE`; `l13 = round(max(0, l11) × l12)`; `l13a = round(l13 × 0.30)` nếu giảm 30% áp, ngược lại 0; `l14 = 0`; `l15 = pit_provisional_paid`; `l16 = disaster_reduction`.
   Đặt `net = l13 − l13a − l14 − l15 − l16`; `l17 = max(0, net)`; `l18 = l17` nếu `l17 ≤ SETTLEMENT_SMALL_EXEMPT`, ngược lại 0; `l19 = l17 − l18`; `l20 = max(0, −net)`. Khi `R(4) > T` mà `l15` là None: `l17..l20` là None, kèm cảnh báo `PROVISIONAL_PAID_REQUIRED` (BLOCKING cho finalize).
   Nếu `R(4) ≤ T`: `l13 = l13a = 0`; `l15` chưa nhập thì coi là 0 (không BLOCKING); `l20 = l15` (toàn bộ số đã tạm nộp thành nộp thừa); kèm `SETTLEMENT_NOT_REQUIRED` (INFO) (spec 3.6.3).
   `l11 < 0` (lỗ): `l13 = 0`. `cogs` âm: tính bình thường, kèm `NEGATIVE_NET_COGS` (INFO).
7. Quý đầu tiên có `R(q) > M` và **mọi quý sau nó trong cùng năm**: `computed = False`, số thuế `None`, `OVER_PCT_MAX` (BLOCKING, chỉ phát ở quý vượt). Áp dụng cả khi trả hàng làm lũy kế quý sau rơi lại dưới `M`. Lúc này `blocked = True`.
8. Ngành không hỗ trợ (`supported_v1 = false`, hoặc `vat_rate` NULL) **không** làm cả quý thành `computed = False`. Cách tính:
   - Ngưỡng `T`, `M`, khoản trừ 1 tỷ (bước 3) và điều kiện giảm 30% đều tính trên **toàn bộ** doanh thu `R(q)`, gồm cả ngành không hỗ trợ.
   - Số thuế (VAT, PIT, tạm nộp) chỉ cộng các bucket thuộc ngành được hỗ trợ. Phần khoản trừ phân bổ cho ngành không hỗ trợ vẫn bị "dùng hết" theo thứ tự tham lam, không chuyển sang ngành khác.
   - Ngành bị loại ghi vào `QuarterOut.excluded_industries`, kèm cảnh báo `UNSUPPORTED_INDUSTRY` / `VAT_RATE_UNVERIFIED` (BLOCKING), nên `blocked = True` và finalize vẫn trả `422 TAX_OUT_OF_SCOPE`. Preview và tổng quan vẫn hiện số một phần.

### 5.3. Làm tròn

`round_half_up(x: Decimal) -> int = int(x.quantize(Decimal("1"), rounding=ROUND_HALF_UP))`, cùng logic `ledger.round_vnd`. Hàm chỉ được gọi ở 4 chỗ: số lũy kế (VAT, PIT, tạm nộp; số sau giảm 30% được làm tròn lại từ số lũy kế đã làm tròn, theo spec 3.7), số trên từng dòng ngành (chỉ để hiển thị), các dòng quyết toán `l09`, `l10_*`, `l13`, `l13a`, và `l15`/`l16` (đã là số nguyên). Không làm tròn số quý: số quý là hiệu của hai số nguyên.

### 5.4. Cảnh báo

| `code` | Mức | Khi nào (engine trừ khi ghi "service") |
|---|---|---|
| `NEAR_EXEMPT_THRESHOLD` | WARNING | `R(q) ≥ WARN_RATIO × T` và `R(q) ≤ T`, chỉ ở quý đầu tiên thỏa; không phát nữa khi đã có quý vượt `T` trước đó |
| `EXEMPT_THRESHOLD_EXCEEDED` | WARNING | quý đầu tiên có `R(q) > T` (`params.quarter`); không lặp lại ở các quý sau |
| `NEAR_PCT_MAX` | WARNING | `R(q) ≥ WARN_RATIO × M` và `R(q) ≤ M`, chỉ ở quý đầu tiên thỏa; không phát nữa khi đã vượt `M` |
| `OVER_PCT_MAX` | BLOCKING | phát **một lần duy nhất**, ở quý đầu tiên có `R(q) > M` (các quý sau đều `computed = False` nhưng không phát lại, bước 7); kèm `method_forced_next_year=true` nếu đang `REVENUE_PERCENT` |
| `NEGATIVE_QUARTER_VAT` / `NEGATIVE_QUARTER_PIT` / `NEGATIVE_QUARTER_PROVISIONAL` | WARNING | số quý < 0 (không tự đưa về 0) |
| `YEAR_WITHIN_EXEMPT` | INFO | lũy kế năm chưa bao giờ vượt 1 tỷ và có doanh thu: hộ thông báo doanh thu năm (01/TKN-CNKD), không khai theo quý (ND68 Điều 8); báo một lần ở quý cuối đã tính |
| `REVENUE_BACK_UNDER_EXEMPT` | INFO | đã vượt 1 tỷ rồi lũy kế tụt xuống không quá 1 tỷ (trả hàng): thuế đã nộp là nộp thừa, hoàn hoặc bù trừ (ND68 Điều 12); chưa có hướng dẫn chính thức quý đó có phải nộp tờ khai, nên khuyên hỏi chi cục thuế |
| `NEGATIVE_NET_REVENUE` | WARNING | doanh thu ròng của quý < 0 (trả hàng nhiều hơn bán) |
| `NEGATIVE_NET_COGS` | INFO | quyết toán có `cogs` < 0 |
| `UNSUPPORTED_INDUSTRY` | BLOCKING | có bucket mà ngành `supported_v1 = false` (`params.industry_code`, `params.revenue`); quý vẫn `computed`, thuế chỉ của ngành hỗ trợ (bước 8) |
| `METHOD_CONFLICT` | WARNING | service: phương pháp của hồ sơ đã lưu khác phương pháp bắt buộc (mục 3.2) |
| `VAT_RATE_UNVERIFIED` | BLOCKING | có bucket mà ngành có `vat_rate` NULL |
| `VAT_REDUCTION_NOT_APPLIED` | INFO | xem 5.2 bước 1 |
| `PROVISIONAL_IS_SUGGESTION` | INFO | `PROFIT_BASED` và `provisional_mode ≠ NONE` |
| `PROVISIONAL_PAID_REQUIRED` | BLOCKING | quyết toán có `R(4) > T` mà chưa có `l15` |
| `SETTLEMENT_NOT_REQUIRED` | INFO | 5.2 bước 6 |
| `PROFILE_MISSING` | WARNING | service: tổng quan đang dùng hồ sơ mặc định |
| `PRIOR_YEAR_REVENUE_MISSING` | WARNING | service: chưa có dữ liệu năm trước và `prior_year_revenue` trống |
| `EINVOICE_REGISTRATION_REQUIRED` / `EINVOICE_REGISTRATION_OVERDUE` | WARNING / CRITICAL | service `obligations` (D-09). Quá hạn khi ngày hôm nay (giờ VN) > hạn; đúng ngày hạn thì chưa quá hạn (QA đã kiểm cả hai ca) |
| `EINVOICE_MISSING` | CRITICAL | service: có hóa đơn `COMPLETED` từ ngày bắt buộc mà chưa có bản gốc `ISSUED` (`params.count`) |
| `SNAPSHOT_RATE_MISMATCH` | WARNING | service: `collector.snapshot_check` đếm được dòng lệch |
| `EXPENSES_EXCLUDED` | INFO | service: số khoản chi bị loại, chia theo lý do |
| `DUPLICATE_DOCUMENT_REF` | WARNING | service: từ `collector.duplicate_document_refs`; không đổi số được trừ |
| `SOURCE_CHANGED_AFTER_FINALIZE` | WARNING | service, trong chi tiết tờ khai FINALIZED: tính lại thấy `inputs_hash` khác |

Thứ tự cảnh báo trong kết quả: theo quý tăng dần, rồi theo `code`, để kết quả lặp lại được.

### 5.5. Bốn ca vàng (spec 3.8), dữ liệu cho test `tests/tax/engine/test_engine_golden.py`

Chung cho cả 4 ca: bộ luật `HKD_2026_V1`, `tax_year = 2026`, `vat_reduction_enabled = false`, mọi bucket `is_vat_reduced_20 = false`, không có hàng trả. Doanh thu nhập vào là **doanh thu ròng từng quý** (không phải lũy kế). "Giảm 30%" nghĩa là `pit_reduction_enabled = true`.

**Ca A** (`REVENUE_PERCENT`, ≤ 1 tỷ). Bucket DISTRIBUTION: Q1 200 000 000, Q2 200 000 000, Q3 200 000 000, Q4 200 000 000.
| Quý | R(q) | VAT cum / quý | PIT cum / quý | Cảnh báo |
|---|---|---|---|---|
| Q1–Q3 | 200tr, 400tr, 600tr | 0 / 0 | 0 / 0 | — |
| Q4 | 800 000 000 | 0 / 0 | 0 / 0 | `NEAR_EXEMPT_THRESHOLD` (800tr = 80% × 1 tỷ, so sánh ≥) |
Có hay không giảm 30% đều cho số 0. Service: `ANNUAL_NOTICE` áp dụng được; `QUARTER` tạo được nhưng mọi số là 0.

**Ca B** (`REVENUE_PERCENT`). Bucket DISTRIBUTION: Q1 400 000 000, Q2 500 000 000, Q3 600 000 000, Q4 500 000 000.
| Quý | R(q) | VAT cum | VAT quý | PIT cum | PIT quý | PIT sau giảm cum | PIT sau giảm quý | Cảnh báo |
|---|---|---|---|---|---|---|---|---|
| Q1 | 400 000 000 | 0 | 0 | 0 | 0 | 0 | 0 | — |
| Q2 | 900 000 000 | 0 | 0 | 0 | 0 | 0 | 0 | `NEAR_EXEMPT_THRESHOLD` |
| Q3 | 1 500 000 000 | 15 000 000 | 15 000 000 | 2 500 000 | 2 500 000 | 1 750 000 | 1 750 000 | `EXEMPT_THRESHOLD_EXCEEDED` |
| Q4 | 2 000 000 000 | 20 000 000 | 5 000 000 | 5 000 000 | 2 500 000 | 3 500 000 | 1 750 000 | — |

**Ca C** (chỉ test engine; v1 ngoài phạm vi). Bộ luật **test**: chép `HKD_2026_V1` nhưng `SERVICE_NO_MATERIAL.supported_v1 = true`. `REVENUE_PERCENT`, không giảm 30%. Bucket Q1: DISTRIBUTION 1 200 000 000; SERVICE_NO_MATERIAL 600 000 000; `through_quarter = 1`.
| | Giá trị |
|---|---|
| VAT cum Q1 | 42 000 000 (= 12 000 000 + 30 000 000) |
| Khoản trừ | SERVICE 600 000 000 trước, DISTRIBUTION 400 000 000 |
| PIT cum Q1 | 4 000 000 (= 800 000 000 × 0,5%) |
| Với bộ luật thật `HKD_2026_V1` (engine bản 2, bước 8) | `blocked = true`, `UNSUPPORTED_INDUSTRY` (industry_code = SERVICE_NO_MATERIAL); Q1 `computed = true`, `excluded_industries = (SERVICE_NO_MATERIAL,)`; VAT = 12 000 000 (chỉ DISTRIBUTION); khoản trừ vẫn vào SERVICE trước nên PIT = 800 000 000 × 0,5% = 4 000 000 |

**Ca D** (`PROFIT_BASED`, `INDUSTRY_RATE_ON_REVENUE`). Bucket DISTRIBUTION: Q1 900 000 000, Q2 700 000 000, Q3 800 000 000, Q4 600 000 000. Quyết toán: `cogs = 2 000 000 000`, `expense_groups = {D: 400 000 000}` (tổng chi được trừ 2,4 tỷ).
| Quý | R(q) | VAT cum / quý | Tạm nộp cum / quý | Tạm nộp sau giảm cum / quý (suy ra, cách b) | Cảnh báo |
|---|---|---|---|---|---|
| Q1 | 900 000 000 | 0 / 0 | 0 / 0 | 0 / 0 | `NEAR_EXEMPT_THRESHOLD`, `PROVISIONAL_IS_SUGGESTION` |
| Q2 | 1 600 000 000 | 16 000 000 / 16 000 000 | 8 000 000 / 8 000 000 | 5 600 000 / 5 600 000 | `EXEMPT_THRESHOLD_EXCEEDED` |
| Q3 | 2 400 000 000 | 24 000 000 / 8 000 000 | 12 000 000 / 4 000 000 | 8 400 000 / 2 800 000 | `NEAR_PCT_MAX` (2,4 tỷ = 80% × 3 tỷ) |
| Q4 | 3 000 000 000 | 30 000 000 / 6 000 000 | 15 000 000 / 3 000 000 | 10 500 000 / 2 100 000 | — (3 tỷ không vượt 3 tỷ) |

| Dòng quyết toán | Không giảm, `pit_provisional_paid = 15 000 000` | Có giảm 30%, `pit_provisional_paid = 10 500 000` |
|---|---|---|
| [09] | 3 000 000 000 | 3 000 000 000 |
| [10] (A = 2 000 000 000, D = 400 000 000) | 2 400 000 000 | 2 400 000 000 |
| [11] | 600 000 000 | 600 000 000 |
| [12] | 0.15 | 0.15 |
| [13] | 90 000 000 | 90 000 000 |
| [13a] | 0 | 27 000 000 |
| [15] | 15 000 000 | 10 500 000 |
| [17] | 75 000 000 | 52 500 000 |
| [18] | 0 | 0 |
| [19] | 75 000 000 | 52 500 000 |
| [20] | 0 | 0 |

Test bổ sung (spec 10.1), cũng thuần engine:
| Ca | Đầu vào (DISTRIBUTION, `REVENUE_PERCENT`, không giảm) | Kỳ vọng |
|---|---|---|
| Biên đúng mốc | Q1 = 1 000 000 000 | VAT 0, PIT 0 |
| Biên vượt 1 đồng | Q1 = 1 000 000 001 | VAT `round(10 000 000,01)` = 10 000 000; PIT `round(0,005)` = 0 |
| Làm tròn 0,5 | Q1 = 1 000 000 050 | VAT 10 000 000,5 → 10 000 001 |
| Làm tròn 0,5 (PIT) | Q1 = 1 000 000 100 | PIT 0,5 → 1; VAT 10 000 001 |
| VAT quý âm | Q3 = 1 100 000 000, Q4 = −200 000 000 | VAT cum 11 000 000 → 0; VAT Q4 = −11 000 000; `NEGATIVE_QUARTER_VAT`, `NEGATIVE_QUARTER_PIT`, `NEGATIVE_NET_REVENUE` (Q4) |
| Giảm 20% | Q4/2026 bucket `f = true` 2 000 000 000, `vat_reduction_enabled = true` | VAT cum = 0,008 × 2 tỷ = 16 000 000 |
| Giảm 20% hết hạn | như trên nhưng `tax_year = 2027` | VAT 20 000 000 + `VAT_REDUCTION_NOT_APPLIED` |
| Giảm 30% ngoài kỳ | Ca B với `tax_year = 2028` (bộ luật test có hiệu lực đến 2028; `applies_to_tax_years = [2026, 2027]`) | PIT sau giảm = PIT |
| Giảm 30% quý trước 29/10/2026 | Ca B, `tax_year = 2026` | Q3 vẫn được giảm (chỉ xét năm thuế): 1 750 000 |
| Vượt 3 tỷ rồi trả hàng | Q1 3 100 000 000, Q2 −200 000 000 | Q1 và Q2 `computed = False`; `OVER_PCT_MAX` chỉ ở Q1; `blocked = true` |
| Quyết toán ≤ 1 tỷ, chưa nhập [15] | `PROFIT_BASED`, R(4) = 800 000 000, `pit_provisional_paid = None` | `l15 = 0`, `l20 = 0`, `SETTLEMENT_NOT_REQUIRED`, không BLOCKING |
| Đầu vào sai | settlement với `REVENUE_PERCENT`; `pit_provisional_paid < 0`; nhóm chi phí `X` | `ValueError` |
| Giá vốn ròng âm | settlement `cogs = −1 000 000` | tính được, `NEGATIVE_NET_COGS` |
| Mode `NONE` | Ca D với `provisional_mode = NONE` | số tạm nộp `None`, không có `PROVISIONAL_IS_SUGGESTION` |
| Tính chất | ngẫu nhiên có seed cố định | Σ số quý = lũy kế cuối; gọi 2 lần ra cùng kết quả; không có trả hàng thì lũy kế không giảm |

---

## 6. Collector

Mọi hàm nhận `(db, store_id, …)`, chạy trong giao dịch người gọi đã mở, chỉ `SELECT`. Ranh giới thời gian tính bằng `engine.periods` thành `[start_utc, end_utc)` giờ VN rồi so trực tiếp trên `completed_at` / `return_time` / `expense_time` để dùng được index. Quý của một dòng = `EXTRACT(QUARTER FROM (ts AT TIME ZONE 'Asia/Ho_Chi_Minh'))`.

**Doanh thu (bán)**:
```sql
SELECT tc.industry_code, EXTRACT(QUARTER FROM (i.completed_at AT TIME ZONE 'Asia/Ho_Chi_Minh'))::int AS quarter,
       (d.vat_reduction_eligible AND ie.status = 'ISSUED' AND ie.vat_reduction_noted) IS TRUE AS is_vat_reduced_20,
       SUM(d.amount) AS revenue
FROM invoices i
JOIN invoice_details d ON d.invoice_id = i.id
JOIN tax_categories tc ON tc.id = d.tax_category_code
LEFT JOIN invoice_einvoices ie ON ie.invoice_id = i.id AND ie.kind = 'ORIGINAL'
WHERE i.store_id = :store_id AND i.status = 'COMPLETED'
  AND i.completed_at >= :year_start AND i.completed_at < :through_end
  AND d.line_type IN ('NORMAL','COMBO_CHILD')
GROUP BY 1, 2, 3
```
**Trạng thái cài đặt của `is_vat_reduced_20` (tạm thời ở S3):** bảng `invoice_einvoices` thuộc migration 3 (S4), nên collector S3 tạm đặt `is_vat_reduced_20 = d.vat_reduction_eligible` (bản chụp lúc bán) và **chưa** kiểm điều kiện hóa đơn điện tử `ISSUED` có `vat_reduction_noted`. Số liệu chưa bị ảnh hưởng, vì engine chỉ áp giảm khi hồ sơ bật `vat_reduction_enabled`, mà cờ này mặc định tắt. Ở S4, `collector/revenue.py` **bắt buộc** thêm `LEFT JOIN invoice_einvoices` cùng điều kiện như câu SQL trên, cho cả truy vấn bán và truy vấn trả. Trước khi xong S4, không được bật `vat_reduction_enabled` trên dữ liệu thật.

**Doanh thu (trả)**, chế độ `RETURN_DATE`: tương tự trên `return_orders r` (`r.status = 'COMPLETED'`, `r.return_time` trong khoảng), `return_order_details rd` (`rd.line_type IN ('NORMAL','COMBO_CHILD')`), JOIN `invoice_details d ON d.id = rd.invoice_detail_id` để lấy ngành và cờ giảm, `LEFT JOIN invoice_einvoices` theo `r.invoice_id`; trả về `−SUM(rd.amount)`. Chế độ `ORIGINAL_SALE_DATE` (lọc và gán quý theo `invoices.completed_at` của hóa đơn gốc) **chưa cài đặt**: hiện chỉ có `RETURN_DATE`, nên bộ luật đặt mode khác phải bị từ chối rõ ràng, không lặng lẽ tính theo `RETURN_DATE`. Hai nhóm kết quả cộng lại theo bộ ba.

**Giá vốn** [10a]: `Σ d.cost_price × d.quantity` (dòng bán `NORMAL`, `COMBO_CHILD` của hóa đơn `COMPLETED` trong năm) `− Σ rd.unit_cost × rd.quantity` (dòng trả không phải `COMBO_PARENT`, phiếu `COMPLETED` trong năm), kể cả dòng trả `restock = false` (theo spec; xem Q-D). Kết quả là `Decimal` vì có số lượng lẻ.

**Chi phí được trừ**: `expenses e JOIN expense_categories c ON c.id = e.category_id JOIN accounts a ON a.id = e.account_id` với `e.store_id = :s`, `c.type = 'EXPENSE'`, `e.expense_time` trong năm. Khoản đủ điều kiện khi đồng thời: `e.status = 'ACTIVE'`, `e.is_tax_deductible`, `e.document_type <> 'NONE'`, `e.pit_expense_group <> 'NONE'`, và (`e.amount < NONCASH_PAYMENT_MIN` hoặc `a.account_type IN ('BANK','E_WALLET')`). Trả tổng theo nhóm, cộng danh sách khoản bị loại với lý do đầu tiên gặp theo thứ tự `VOIDED`, `NOT_DEDUCTIBLE_CATEGORY`, `NO_DOCUMENT`, `NO_GROUP`, `CASH_OVER_LIMIT`.

**Digest** cho `inputs_hash`: mỗi nguồn một chuỗi `encode(sha256(convert_to(string_agg(<khóa>, ',' ORDER BY <khóa>), 'UTF8')), 'hex')`. Khóa hóa đơn là `i.id`. Khóa phiếu trả là `r.id`. Khóa chi phí là `e.id || ':' || e.status || ':' || e.document_type || ':' || e.pit_expense_group`. Khóa hóa đơn điện tử là `ie.id || ':' || (ie.status = 'ISSUED')`, chỉ lấy dòng `ORIGINAL` có `vat_reduction_noted = true` (vòng sửa S5/S6: collector chỉ cấp giảm VAT 20% khi hóa đơn `ISSUED` và có ghi chú, nên hóa đơn không ghi chú chuyển `PENDING` → `FAILED` → `ISSUED` không được làm đổi `inputs_hash`). Khi đó `inputs_hash = sha256(JSON chuẩn hóa {rule_set_code, engine_version, profile, manual_inputs, through_quarter, các digest, các bucket})`, trong đó JSON có khóa sắp xếp và `Decimal` ghi thành chuỗi.

**Trùng số chứng từ**: collector trả thêm `duplicate_document_refs`, là các nhóm phiếu chi được trừ có cùng (`document_type`, `document_ref`). Đây chỉ là cảnh báo: không chặn, không đổi số được trừ. Service (S4, S5) chuyển thành cảnh báo `DUPLICATE_DOCUMENT_REF`.

**Kiểm snapshot**: đếm dòng `invoice_details` trong kỳ có `vat_rate_snapshot <> rates[industry].vat_rate` hoặc `pit_rate_snapshot <> rates[industry].pit_rate`.

---

## 7. Service, API, phân quyền, gói

### 7.1. Phân quyền (sửa `app/core/permissions.py`)

- Thêm `"tax.view"` vào `ALL_FLAGS`. `ROLE_DEFAULTS` không đổi: ADMIN có mọi cờ, MANAGER và STAFF không có `tax.view` lẫn `tax.manage`. Kết quả khớp BR-TAX-07.
- Hai cờ **không** vào `ADMIN_ONLY`. Đây là **cờ quyền**, không gắn với vai trò: mọi người dùng được ADMIN cấp cờ, kể cả STAFF, đều dùng được endpoint tương ứng. Máy chủ chỉ kiểm cờ, không kiểm tên vai trò (giống `report.view`, `tax.manage` hiện tại). Xem câu hỏi Q-B.
- Endpoint đọc dùng `require_any_permission("tax.view", "tax.manage")`; endpoint ghi dùng `require_permission("tax.manage")`. `/auth/me` tự trả cờ mới qua `effective_permissions`.
- Sửa bảng 3.1 của SS (việc của BA): thêm dòng `tax.view` (ADMIN ✅, MANAGER ❌, STAFF ❌).

### 7.2. Gói và chế độ chỉ đọc

- Tạo `app/services/entitlements.py`:
  ```python
  async def ensure_feature(db: AsyncSession, store_id: uuid.UUID, feature: str) -> None:
      """403 ENTITLEMENT_REQUIRED {"feature": feature} khi gói không có tính năng. Chưa có M12: luôn qua."""
  ```
  Thiết kế **fail-closed**: khi M12 thay thân hàm, cửa hàng không có gói, gói không đọc được, hoặc gói không liệt kê tính năng thì đều coi là **không có** tính năng (403), không bao giờ mặc định cho qua.
  Mọi route `/tax` gắn dependency `require_feature("TAX_EXPORT")` (trong `tax/api/deps.py`), đặt **sau** bước kiểm cờ quyền. Hiện `ensure_feature` luôn cho qua cho tới khi có M12. Tên tính năng `TAX_EXPORT` lấy theo RM 6.11 mục 9 (BASIC không có; TRIAL, STANDARD, PRO có).
- Thứ tự dependency theo RM 4.2: token → cờ quyền → `require_feature` → `require_writable_store` (chỉ route ghi) → validate thân request.
- Khi `EXPIRED`/`CANCELLED` (có hiệu lực lúc `ENFORCE_SUBSCRIPTION_READ_ONLY = true`): mọi `GET`, `POST /tax/declarations/preview` (không ghi) và export đều chạy được (BR-SUB-03). Các route ghi trả `403 SUBSCRIPTION_READ_ONLY`: `PUT` hồ sơ, `PUT` tồn đầu kỳ, tạo/tính lại DRAFT, finalize, amend, submitted, retry, đăng ký hóa đơn điện tử, cập nhật chứng từ chi phí. Worker vẫn gửi hóa đơn điện tử đang chờ, vì đó là nghĩa vụ phát sinh từ bán hàng trước khi hết hạn.

### 7.3. API (prefix `/api/v1/tax`, snake_case, tiền là số nguyên JSON)

| Phương thức, đường dẫn | Quyền | Ghi? | Mô tả |
|---|---|---|---|
| `GET /tax/summary?year=` | view | — | R lũy kế đến hiện tại, tỷ lệ so `T` và `M`, ước tính VAT/TNCN lũy kế và quý hiện tại, `einvoice_status`, `einvoice_deadline`, cảnh báo |
| `GET /tax/rule-sets/current?date=` | view | — | Bộ luật kèm `source_ref`, `verification` (spec 10.3) |
| `GET /tax/profiles/{year}` | view | — | Hồ sơ (hoặc mặc định với `exists=false`) kèm `einvoice_status` tính toán |
| `PUT /tax/profiles/{year}` | manage | ✓ | **Thay toàn bộ** (trường vắng về mặc định; Android gửi đủ trường); thêm mới hoặc cập nhật; kiểm khóa phương pháp (3.2); ghi audit |
| `POST /tax/declarations/preview` | view | — | Thân `{tax_year, period_type, period_no, manual_inputs?}` → `TaxResult` + `inputs_hash`, không lưu |
| `POST /tax/declarations` | manage | ✓ | Cùng thân: tạo DRAFT (201) hoặc tính lại DRAFT đang có (200) |
| `GET /tax/declarations?tax_year=&period_type=&status=&limit=&cursor=` | view | — | Danh sách, keyset theo (`tax_year`, `period_type`, `period_no`, `amendment_no`) |
| `GET /tax/declarations/{id}` | view | — | Chi tiết + dòng + `source_changed` (chỉ với FINALIZED/SUBMITTED) |
| `POST /tax/declarations/{id}/finalize` | manage | ✓ | Thân `{inputs_hash}` (hash người dùng đã xem) |
| `POST /tax/declarations/{id}/amend` | manage | ✓ | Tạo DRAFT `amendment_no + 1` |
| `POST /tax/declarations/{id}/submitted` | manage | ✓ | Thân `{submitted_at, submission_ref}` |
| `GET /tax/declarations/{id}/export?format=xlsx` | view | — | Bảng đối chiếu; bản DRAFT có chữ "NHÁP" (BR-TAX-05) |
| `GET /tax/books/{code}?from=&to=&format=json\|xlsx` | view | — | `code ∈ S1A, S2A, S2B, S2C, S2D, S2E, BK_STK, BK_HTK`; kỳ ≤ 366 ngày |
| `GET`, `PUT /tax/opening-inventory/{as_of_date}` | view / manage | PUT ✓ | 01/BK-HTK |
| `PUT /tax/expenses/{expense_id}/document` | manage | ✓ | `{document_type, document_ref, pit_expense_group}` → `ExpenseService.set_tax_document`. Gửi giá trị giống hệt hiện tại thì không làm gì: trả 200, không ghi audit; bước này chạy trước bước kiểm kỳ đã chốt (mục 8) |
| `GET /tax/einvoices?status=&kind=&limit=&cursor=` | view | — | Danh sách kèm `attempt`, `next_attempt_at`, `needs_adjustment` |
| `GET /tax/einvoices/missing?from=&to=` | view | — | Hóa đơn `COMPLETED` chưa có bản gốc ISSUED kể từ ngày bắt buộc |
| `GET /tax/einvoices/{einvoice_id}` | view | — | Chi tiết một hóa đơn điện tử kèm lịch sử outbox (thêm ở S6; id là `invoice_einvoices.id`, không phải id hóa đơn bán; cửa hàng khác → 404) |
| `POST /tax/einvoices/{einvoice_id}/retry` | manage | ✓ | Mục 9.4. Đường dẫn giữ **`{einvoice_id}`** (id của `invoice_einvoices`), không phải id hóa đơn bán: một hóa đơn bán có thể có nhiều chứng từ (gốc, điều chỉnh), nên chỉ id chứng từ chỉ đúng một dòng (quyết định vòng sửa S5/S6) |
| `POST /tax/einvoices/registration` | manage | ✓ | Gọi mock `/v1/registrations` đồng bộ (timeout 10 s). Kiểm MST trước khi gọi (mục 9.7): trống → 422 `TAX_CODE_REQUIRED`, sai định dạng → 400 `VALIDATION_FAILED`, đã có cửa hàng khác đăng ký → 409 `TAX_CODE_TAKEN` |
| `GET /tax/einvoices/reconciliation?tax_year=&quarter=` | view | — | Doanh thu POS so với tổng ISSUED ở mock, liệt kê phần lệch (spec 8 quy tắc 5). Hỏi mock bằng MST đã đăng ký (không dùng `stores.tax_code`); cửa hàng chưa đăng ký không có chứng từ ở mock. Gọi mock TRƯỚC khi mở snapshot (không giữ giao dịch qua HTTP). Danh sách mock cắt ở 5000 hoặc phần lệch cắt ở 500 thì `truncated = true`; mock bị cắt thì `einvoice_total` và `difference` là `null` (không khẳng định tổng). Tối đa 6 lần gọi mock mỗi cửa hàng mỗi phút (429 `RATE_LIMITED`) |

M9 `POST /expenses` nhận thêm 3 trường không bắt buộc (mặc định `NONE`/null). Request có **bất kỳ** trường chứng từ nào khác mặc định thì người gọi cần thêm cờ `tax.manage` (ngoài `cashbook.write`); thiếu cờ → `403 PERMISSION_DENIED`. Bước kiểm này chạy **trước** bước phát lại idempotency. Audit `CREATE` của phiếu ghi kèm 3 trường. `compute_request_hash` phải bỏ qua trường vắng hoặc mặc định, để request gửi lại cùng nội dung cũ sau khi triển khai vẫn ra đúng hash cũ (không bị `409 DUPLICATE_REQUEST` giả). M2 `PATCH /products/{id}` nhận thêm `vat_reduction_status` (quyền `product.write`). Công cụ đặt hàng loạt theo nhóm hàng chưa làm (Q-C).

### 7.4. Quy tắc service tờ khai

- `QUARTER` q: tính đến hết quý q. Tạo DRAFT được cả khi quý chưa kết thúc, nhưng finalize thì phải sau ngày cuối quý theo giờ VN, nếu không trả `422 TAX_PERIOD_NOT_ENDED`.
- `ANNUAL_NOTICE`: chỉ khi R(năm) ≤ T; finalize sau 31/12.
- `ANNUAL_SETTLEMENT`: chỉ khi `PROFIT_BASED`. `manual_inputs.pit_provisional_paid` bắt buộc khi finalize nếu R(năm) > T; nếu R(năm) ≤ T mà bỏ trống thì coi là 0. Áp dụng không đúng điều kiện → `422 TAX_DECLARATION_NOT_APPLICABLE`.
- Finalize: tính lại và so với `inputs_hash` trong thân request. Khác thì `409 TAX_DRAFT_STALE` (người dùng phải xem lại). `result.blocked` → `422 TAX_OUT_OF_SCOPE` kèm danh sách cảnh báo BLOCKING.
- Amend: chỉ từ bản có `amendment_no` lớn nhất của kỳ, bản đó phải là FINALIZED hoặc SUBMITTED; nếu không trả `409 TAX_NOT_LATEST_AMENDMENT`. Kỳ đang có DRAFT → `409 TAX_DRAFT_EXISTS`.
- `POST /tax/declarations` khi bản mới nhất của kỳ đã chốt → `409 TAX_DECLARATION_FINALIZED` (phải dùng amend).
- `submitted` cho bản chưa FINALIZED → `409 TAX_DECLARATION_NOT_FINALIZED`.
- Audit (`services.audit`, `module="TAX"`): `PROFILE_UPDATE`, `DECLARATION_DRAFT`, `DECLARATION_FINALIZE` (bắt buộc theo BR-SEC-05 "chốt kỳ thuế"), `DECLARATION_AMEND`, `DECLARATION_SUBMITTED`, `EXPENSE_TAX_DOCUMENT`, `EINVOICE_REGISTER`, `EINVOICE_RETRY`.

### 7.5. Mã lỗi riêng M11 (thay danh sách ở RM 6.11)

| Mã | HTTP | Ý nghĩa |
|---|---|---|
| `TAX_PERIOD_INVALID` | 400 | Năm, loại kỳ, số kỳ sai |
| `TAX_PROFILE_REQUIRED` | 422 | Chưa có hồ sơ thuế năm |
| `TAX_METHOD_LOCKED` | 422 | Đang trong 2 năm khóa phương pháp, hoặc bị ép theo lợi nhuận |
| `TAX_PERIOD_NOT_ENDED` | 422 | Chốt kỳ chưa kết thúc |
| `TAX_DECLARATION_NOT_APPLICABLE` | 422 | Loại tờ khai không áp dụng cho hồ sơ hoặc doanh thu |
| `TAX_OUT_OF_SCOPE` | 422 | Có cảnh báo BLOCKING (vượt 3 tỷ, ngành ngoài phạm vi, thiếu số đã tạm nộp) |
| `TAX_PROFIT_METHOD_UNSUPPORTED` | 422 | Phương pháp lợi nhuận bị tắt (`TAX_PROFIT_METHOD_ENABLED = false`): lưu hồ sơ PROFIT_BASED, hoặc tính/chốt tờ khai của hồ sơ PROFIT_BASED đã lưu |
| `TAX_DECLARATION_FINALIZED` | 409 | Sửa bản đã chốt |
| `TAX_DECLARATION_NOT_FINALIZED` | 409 | Ghi nhận đã nộp cho bản chưa chốt |
| `TAX_DRAFT_EXISTS` | 409 | Kỳ đã có bản nháp |
| `TAX_DRAFT_STALE` | 409 | Số liệu nguồn đổi so với bản người dùng đã xem |
| `TAX_NOT_LATEST_AMENDMENT` | 409 | Khai bổ sung, hoặc ghi nhận đã nộp, không ở bản mới nhất của kỳ |
| `TAX_RULE_SET_NOT_FOUND` | 404 | `GET /tax/rule-sets/current`: không có bộ luật nào hiệu lực tại ngày hỏi |
| `TAX_RULE_SET_AMBIGUOUS` | 500 | Có từ 2 bộ luật `ACTIVE` chồng nhau (danh sách bản khớp chỉ ghi log) |
| `TAX_RULE_SET_MISSING` | 500 | Service nội bộ không tìm được bộ luật cho kỳ (lỗi cấu hình) |
| `TAX_CODE_REQUIRED` | 422 | Đăng ký hóa đơn điện tử khi `stores.tax_code` trống |
| `TAX_CODE_TAKEN` | 409 | Mã số thuế đã được cửa hàng khác đăng ký hóa đơn điện tử (chỉ mục unique từng phần trên `registered_tax_code`) |
| `TAX_CODE_LOCKED` | 409 | `PATCH /store` đổi hoặc xóa `tax_code` của cửa hàng đã đăng ký hóa đơn điện tử (`ACCEPTED`) |
| `EINVOICE_NOT_REGISTERED` | 422 | Gửi lại khi cửa hàng chưa đăng ký |
| `EINVOICE_RETRY_NOT_ALLOWED` | 409 | Hóa đơn đã ISSUED hoặc CANCELLED |
| `EINVOICE_REPLACE_NOT_ALLOWED` | 409 | Lập hóa đơn thay thế khi hóa đơn gốc chưa ISSUED, đã có bản thay thế đang chờ hoặc đã phát hành, đã có hóa đơn điều chỉnh, hoặc đơn bán đã có phiếu trả hàng |
| `EINVOICE_ADJUST_NOT_ALLOWED` | 409 | Lập hóa đơn điều chỉnh thông tin khi hóa đơn gốc chưa ISSUED, không phải hóa đơn bán gốc (bản thay thế không điều chỉnh được), đã có bản thay thế, hoặc đang có một điều chỉnh thông tin chờ xử lý |
| `EINVOICE_PROVIDER_UNAVAILABLE` | 503 | Đăng ký đồng bộ mà mock không phản hồi |

---

## 8. Ranh giới giao dịch và khóa

| Use case | Giao dịch | Khóa |
|---|---|---|
| `GET` tổng quan, preview, danh sách, xuất, sổ | `begin_snapshot` (REPEATABLE READ READ ONLY, `app/core/db_snapshot.py`), như M9 | Không |
| `PUT` hồ sơ | Một giao dịch | `INSERT … ON CONFLICT (store_id, tax_year) DO NOTHING`, rồi `SELECT … FOR UPDATE` dòng hồ sơ. Đọc hồ sơ năm Y−1 (không khóa) |
| Tạo/tính lại DRAFT, amend | Một giao dịch **READ COMMITTED** (mọi thao tác ghi tờ khai đều chạy READ COMMITTED, như Finalize; chỉ các `GET` dùng snapshot REPEATABLE READ) | `SELECT tax_profiles … FOR UPDATE` (khóa ở mức cửa hàng-năm; mọi thao tác ghi tờ khai của năm phải lấy khóa này **trước**), sau đó collector đọc. Hai người bấm cùng lúc thì một người chờ; `uq_tax_declarations_one_draft` là chốt cuối |
| Finalize | Một giao dịch **READ COMMITTED** (mặc định, có chủ ý) | Khóa hồ sơ, rồi `SELECT tax_declarations … FOR UPDATE`; tính lại, so hash, cập nhật, ghi audit. Lý do READ COMMITTED (không REPEATABLE READ): sau khi chờ khóa hồ sơ, finalize phải thấy chứng từ nguồn đã commit trong lúc chờ để so hash với dữ liệu mới nhất; REPEATABLE READ giữ ảnh chụp từ câu lệnh đầu và sẽ so với dữ liệu cũ. Các chứng từ nguồn đổi sau khi so hash nhưng trước commit đã bị chặn ở đường M9 (`FOR SHARE tax_profiles`), còn bán hàng POS không có khóa này nên phần chênh nhỏ đó được chấp nhận và hiện ở `source_changed` khi đọc lại (quyết định vòng sửa S5/S6) |
| Submitted | Một giao dịch | `FOR UPDATE` dòng tờ khai; sau khi giữ khóa kiểm `submitted_at >= finalized_at` (400) và bản này là bản mới nhất của kỳ (409 `TAX_NOT_LATEST_AMENDMENT`). Khai bổ sung chỉ tạo được từ bản mới nhất dưới khóa của chính dòng đó, nên không có bản mới nào xuất hiện xen vào |
| Cập nhật chứng từ chi phí | Một giao dịch, **một hàm service** | Nếu giá trị không đổi thì trả 200 ngay (no-op, không audit), trước bước kiểm kỳ (khớp 7.3). Ngược lại: `SELECT tax_profiles … FOR SHARE` (cửa hàng, năm của `expense_time`), rồi `FOR UPDATE` dòng `expenses`, kiểm kỳ chứa phiếu chưa chốt, ghi 3 cột. Kiểm và ghi nằm trong cùng giao dịch. Không đổi tiền và sổ cái |
| Khóa kỳ cho M9 (tạo phiếu lùi ngày vào kỳ đã chốt, hủy phiếu thuộc kỳ đã chốt) | Trong giao dịch của M9 | Cùng mẫu: `FOR SHARE tax_profiles` → khóa phiếu → kiểm kỳ → ghi. Làm ở **S5**, cùng API chốt |
| Bán hàng M5, trả hàng M8 | **Không đổi** (thêm 1 cột chụp ở dòng hóa đơn) | Không có khóa mới |
| Quét tạo hóa đơn điện tử | Mỗi cửa hàng một giao dịch ngắn | `INSERT … ON CONFLICT DO NOTHING` theo unique từng phần; không khóa `invoices`. FK lấy `FOR KEY SHARE` trên dòng hóa đơn, khóa này tương thích với `FOR NO KEY UPDATE` của POS nên không chặn bán |
| Gửi outbox | Giao dịch 1: lấy việc (`FOR UPDATE SKIP LOCKED`, đặt `SENDING`, `locked_until`), commit. Gọi HTTP **ngoài** giao dịch. Giao dịch 2: ghi kết quả | `SKIP LOCKED` nên chạy nhiều bản server vẫn an toàn |
| Gửi lại | Một giao dịch | `FOR UPDATE` dòng `invoice_einvoices` và dòng outbox đang chạy |

Thứ tự khóa chung: `tax_profiles` → `tax_declarations`; `tax_profiles` → `expenses`; `invoice_einvoices` → `einvoice_outbox`. Finalize (S5) lấy `FOR UPDATE tax_profiles`; sửa chứng từ và các thao tác M9 động tới kỳ lấy `FOR SHARE tax_profiles`. Nhờ vậy không thể chốt kỳ xen giữa lúc kiểm kỳ và lúc ghi phiếu. Không có luồng nào khóa ngược thứ tự này.

---

## 9. Hóa đơn điện tử

### 9.1. Giao diện provider (`einvoice/provider.py`)

```python
class ProviderOk(NamedTuple):
    status: Literal["RECEIVED", "ISSUED"]; provider_ref: str
    series: str | None; number: int | None; tax_authority_code: str | None; issued_at: datetime | None
class ProviderRejected(NamedTuple):   # dữ liệu sai, chưa đăng ký: không thử lại
    code: str; message: str
class ProviderTransient(NamedTuple):  # mạng, timeout, 408/429/5xx: thử lại
    message: str
ProviderResult = ProviderOk | ProviderRejected | ProviderTransient

class EinvoiceProvider(Protocol):
    async def register(self, store_tax_code: str, payload: dict) -> ProviderResult: ...
    async def issue(self, payload: dict, idempotency_key: UUID) -> ProviderResult: ...
    async def adjust(self, original_ref: str, payload: dict, idempotency_key: UUID) -> ProviderResult: ...
    async def replace(self, original_ref: str, payload: dict, idempotency_key: UUID) -> ProviderResult: ...
    async def notify_error(self, original_ref: str, payload: dict, idempotency_key: UUID) -> ProviderResult: ...
    async def status(self, provider_ref: str) -> ProviderResult: ...
    async def list_issued(self, store_tax_code: str, start: datetime, end: datetime) -> list[dict]: ...
```

`HttpEinvoiceProvider` dùng `httpx.AsyncClient` (đã có trong requirements), timeout kết nối 3 s, đọc 10 s, header `X-Api-Key`. Ánh xạ: 2xx → `ProviderOk`; 4xx trừ 408 và 429 → `ProviderRejected`; 408, 429, 5xx, lỗi mạng, timeout → `ProviderTransient`. **401 và 403 cũng là `ProviderTransient`** (quyết định vòng sửa S5/S6): khóa API sai là lỗi cấu hình, không được làm cả hàng đợi thành `DEAD`; sửa khóa thì hàng đợi tự chạy lại. Thân 2xx không đọc được (JSON hỏng, thiếu hoặc quá dài trường, `provider_ref` không khớp `^[A-Za-z0-9-]{1,100}$`) cũng là `ProviderTransient`; `provider_ref` được `quote` khi ghép đường dẫn. `list_issued` nhận thêm `limit` (mặc định 5000) và `aclose()` đóng client httpx khi tắt server; `lifespan` luôn dựng provider khi `EINVOICE_PROVIDER != NONE` (cấu hình sai thì server không khởi động, BR-SEC-04), còn worker chạy theo `EINVOICE_WORKER_ENABLED`.

Cấu hình (`core/config.py`): `EINVOICE_PROVIDER` (`NONE` | `MOCK`, mặc định `NONE`), `EINVOICE_MOCK_BASE_URL`, `EINVOICE_MOCK_API_KEY`, `EINVOICE_WORKER_ENABLED` (mặc định true), `EINVOICE_WORKER_SECONDS` (15), `EINVOICE_BATCH_SIZE` (50). Theo BR-SEC-04: khi `ENVIRONMENT = production` và `EINVOICE_PROVIDER = MOCK` mà thiếu khóa thì ứng dụng không khởi động. Test backend dùng `InMemoryEinvoiceProvider` (lỗi, trễ, trùng đều điều khiển được), không cần container mock.

### 9.2. Khi nào tạo hóa đơn điện tử (scanner)

- Chỉ xét cửa hàng có `einvoice_provider_configs.registration_status = 'ACCEPTED'`. Cửa hàng phải đăng ký nhưng chưa đăng ký (`REQUIRED_PENDING_REGISTRATION`) **không** được tạo bản ghi; các hóa đơn này hiện ở `/tax/einvoices/missing` (spec 8 quy tắc 2: chỉ báo cáo, không tự lập bù; xem Q-G).
- Bản gốc: hóa đơn `COMPLETED` có `completed_at ≥ registered_at` mà chưa có dòng `ORIGINAL` → tạo `invoice_einvoices(kind=ORIGINAL, status=PENDING, amount_total = payment_amount, vat_reduction_noted)` và `einvoice_outbox(operation=ISSUE, payload, next_attempt_at = now)`.
- `vat_reduction_noted = true` khi đồng thời: `tax_profiles.vat_reduction_enabled` của năm, `completed_at` (ngày VN) nằm trong hiệu lực `VAT_REDUCTION_20`, và có ít nhất một dòng `vat_reduction_eligible`. Khi đó payload mang dòng ghi chú theo ND174 Điều 1.3.b.
- Điều chỉnh: phiếu trả `COMPLETED` của hóa đơn đã có dòng `ORIGINAL` mà chưa có dòng `ADJUSTMENT` → tạo `ADJUSTMENT` (`amount_total = −Σ return_order_details.amount` của các dòng `NORMAL`/`COMBO_CHILD`, luôn bằng tổng các dòng của payload, khớp spec 16 điểm 12; không dùng `total_refund_amount`; phiếu có tổng 0 đồng bị bỏ qua vì mock từ chối điều chỉnh không âm, `original_id`) cùng outbox `ADJUST`. Worker hoãn thao tác `ADJUST` (đặt lại `next_attempt_at`, không tăng `attempt`) cho tới khi bản gốc `ISSUED`.
- Mỗi lượt quét tối đa `EINVOICE_BATCH_SIZE` chứng từ mỗi cửa hàng.

### 9.3. Worker

`run_einvoice_loop(session_factory, provider, interval)` khởi động trong `lifespan` (giống `run_expiry_loop`) khi `EINVOICE_PROVIDER != NONE` và `EINVOICE_WORKER_ENABLED`. Một lượt gồm 3 bước, bước nào lỗi cũng không làm hỏng các bước còn lại:
1. `scan_once` (9.2).
2. `drain_outbox_once`: lấy tối đa `EINVOICE_BATCH_SIZE` dòng `state IN ('PENDING','SENDING') AND next_attempt_at ≤ now AND (locked_until IS NULL OR locked_until < now)`, `FOR UPDATE SKIP LOCKED`, đặt `SENDING`, `locked_until = now + 120 s`, `attempt += 1`. Mỗi cửa hàng tối đa 20 dòng mỗi lô, xếp xen kẽ từng cửa hàng (hàng đợi lớn của một cửa hàng không làm đói cửa hàng khác). `locked_until` của dòng thứ n trong lô là `now + 120 s + n × 15 s` vì các dòng gửi tuần tự; kết quả được ghi bằng thời điểm thực lúc nhận trả lời. Dòng `ADJUST`/`REPLACE` chờ bản gốc ghi lý do vào `last_error` (chờ phát hành, hoặc bản gốc `FAILED` cần gửi lại bản gốc trước). Gọi provider với `idempotency_key = outbox.id`. Kết quả:
   - `ProviderOk(ISSUED)`: chứng từ `ISSUED`; outbox `DONE`. Với `ADJUST`/`REPLACE`, bản gốc giữ `ISSUED` (riêng `REPLACE` làm bản gốc thành `CANCELLED`).
   - `ProviderOk(RECEIVED)`: chứng từ giữ `PENDING`, lưu `provider_ref`; outbox `DONE`. Trạng thái cuối do bước 3 lấy về.
   - `ProviderRejected`: chứng từ `FAILED`, ghi `error_code`, `error_message`, `first_failed_at` (nếu đang trống); outbox `DEAD`.
   - `ProviderTransient`: chứng từ giữ `PENDING`, ghi `first_failed_at` nếu trống, ghi `error_message`; outbox `PENDING` với `next_attempt_at = now + min(30 s × 2^(attempt−1), 30 phút) × (1 ± 20% jitter)`. Lỗi tạm thời được thử lại mãi, không bao giờ chuyển `DEAD`. Khi `attempt ≥ 10` hoặc chứng từ chờ quá 24 h, service phát cảnh báo `EINVOICE_MISSING`.
3. `sync_pending_once`: chứng từ `PENDING` có `provider_ref`, `updated_at < now − 60 s`, tối đa 50 → gọi `provider.status`.

Test gọi trực tiếp từng hàm `*_once` với `now` truyền vào; không chạy vòng lặp.

### 9.4. Gửi lại (`POST /tax/einvoices/{einvoice_id}/retry`)

- `PENDING` có outbox đang chạy: đặt `next_attempt_at = now` (200, `action = DUE_NOW`), tối đa 6 lần mỗi giờ cho mỗi chứng từ để không vô hiệu hóa backoff; quá giới hạn thì `action = NONE`. Audit `EINVOICE_RETRY` chỉ ghi khi `action` khác `NONE`.
- `FAILED`: dựng lại payload từ dữ liệu hiện tại, tạo outbox **mới** (khóa idempotency mới, vì lần trước bị từ chối nên chưa phát hành gì), chứng từ về `PENDING`.
- `ISSUED`/`CANCELLED` → `409 EINVOICE_RETRY_NOT_ALLOWED`. Cửa hàng chưa đăng ký → `422 EINVOICE_NOT_REGISTERED`.

### 9.4a. Lập hóa đơn thay thế (`POST /tax/einvoices/{einvoice_id}/replace`)

Dùng khi hóa đơn đã phát hành sai người mua hoặc lệch với đơn bán (ví dụ khách xin xuất lại cho công ty). Cần `tax.manage`.

- Body `{id, buyer}`: `id` là UUIDv7 do máy khách sinh, làm id của hóa đơn mới; `buyer` (có thể bỏ) thay khối người mua, bỏ thì giữ người mua của đơn bán. `buyer` có `type` (`personal` hoặc `company`), `name`, `tax_code`, `address`, `email` như lúc bán, thêm `contact_name` (tên người mua khi `name` là tên công ty) và `phone` (8 đến 15 chữ số, có thể có dấu `+`). Gửi SePay: có `contact_name` thì `name` = người mua và `legal_name` = công ty, không có thì `name` giữ nguyên là tên in trên hóa đơn (Sandbox 2026-12-17 trả đủ ba trường như đã gửi).
- Tạo hóa đơn `kind = REPLACEMENT`, `original_id` trỏ về hóa đơn gốc, trạng thái `PENDING`, kèm một dòng outbox `REPLACE` (payload dựng từ đơn bán hiện tại). Mới: 201. Gửi lại cùng `id` và cùng nội dung: 200, trả bản đã tạo. Cùng `id` khác nội dung: `409 DUPLICATE_REQUEST`.
- Hóa đơn gốc vẫn `ISSUED` cho tới khi bản thay thế `ISSUED`; khi đó worker gọi SePay hủy hóa đơn gốc (`CANCELLED`).
- Chỉ thay thế được hóa đơn bán `ISSUED` (gốc hoặc chính một bản thay thế). Từ chối `409 EINVOICE_REPLACE_NOT_ALLOWED` khi: đã có bản thay thế `PENDING`/`ISSUED`; đã có hóa đơn điều chỉnh; đơn bán có phiếu trả hàng (SePay không cho vừa điều chỉnh vừa thay thế). Chưa đăng ký: `422 EINVOICE_NOT_REGISTERED`.
- Bản thay thế `FAILED` gửi lại bằng `/retry`, dùng đúng payload (người mua) đã gửi trước đó.
- Giới hạn đã biết: trả hàng phát sinh sau khi đã thay thế không điều chỉnh được ở SePay (bản thay thế chỉ thay thế tiếp, không điều chỉnh). SePay Sandbox trả `422 INVALID_ORIGIN_INVOICE` ("Hóa đơn thay thế chỉ được xử lý tiếp bằng hình thức thay thế") khi điều chỉnh một hóa đơn thay thế (thử 2026-12-17). Vì vậy bộ quét không tự tạo hóa đơn điều chỉnh cho phiếu trả của đơn đã có bản thay thế `PENDING`/`ISSUED`; dòng đó nằm trong đối soát với lý do `ADJUSTMENT_NOT_ISSUED` để người dùng xử lý tay.
- Đã thử trên SePay Sandbox (2026-12-17): thay thế phát hành được và hóa đơn gốc chuyển `Đã hủy`. Sandbox định kỳ xóa hóa đơn cũ, hóa đơn gốc phát hành từ ngày trước thường trả 404 nên không thay thế hoặc điều chỉnh được.

### 9.4b. Lập hóa đơn điều chỉnh thông tin (`POST /tax/einvoices/{einvoice_id}/adjust-info`)

Dùng khi chỉ sai thông tin người mua, số tiền vẫn đúng. Hóa đơn gốc vẫn hiệu lực, hóa đơn điều chỉnh đi kèm in thông tin đúng. Cần `tax.manage`.

- Body `{id, buyer, note}`: `id` là UUIDv7 do máy khách sinh (id của hóa đơn mới); `buyer` (cùng dạng như ở thay thế, có thêm `contact_name` và `phone`) là **toàn bộ** khối người mua đúng (SePay in nguyên văn, không lấy bù từ hóa đơn gốc); `note` (tối đa 200 ký tự) là một dòng nội dung in trên hóa đơn.
- Tạo hóa đơn `kind = INFO_ADJUSTMENT` (migration `z2b4d6f8a0c1`: cột `kind` rộng 20 ký tự, CHECK nhận giá trị mới), `original_id` trỏ về hóa đơn gốc, `amount_total = 0`, không có `return_order_id`. Một dòng outbox `ADJUST` có payload `adjustment_type = "info"`; mapping gửi `buyer`, một dòng `line_type = 4` và `total_amount = 0`. Mới: 201; gửi lại cùng `id` và cùng nội dung: 200.
- Chỉ điều chỉnh thông tin được hóa đơn bán **gốc** (`ORIGINAL`) đã `ISSUED`. Làm được nhiều lần, mỗi lần chờ lần trước xong. Không đụng đối soát và thuế: loại này không vào `find_issued_documents`, nên không cộng vào doanh thu.
- Loại trừ với thay thế: đã có điều chỉnh thông tin `PENDING`/`ISSUED` thì không thay thế được; đã có bản thay thế thì không điều chỉnh thông tin được. Hóa đơn đã trả hàng (điều chỉnh giảm) vẫn điều chỉnh thông tin được, nhưng không thay thế được.
- Đã thử trên SePay Sandbox (2026-12-17): phát hành, tổng 0, người mua và dòng nội dung tiếng Việt có dấu giữ nguyên; điều chỉnh trên hóa đơn thay thế bị từ chối.
- Không làm: điều chỉnh tăng và tăng/giảm. POS không có nghiệp vụ sửa đơn đã hoàn tất làm căn cứ, nên hóa đơn điều chỉnh tiền sẽ lệch sổ và tờ khai.

### 9.5. Ranh giới với bán hàng

POS hoàn tất hóa đơn đúng như hiện nay (`lifecycle.complete_invoice`). Không có bước nào trong giao dịch bán gọi M11 hay HTTP, nên mock sập hoặc lỗi không thể làm hỏng hay chậm việc bán (spec 8 quy tắc 1, Q10). Hóa đơn `invoices` không bị sửa (I-14): mọi trạng thái hóa đơn điện tử nằm ở `invoice_einvoices`. Độ trễ từ lúc `COMPLETED` đến lúc gửi đi tối đa khoảng một chu kỳ worker. Điều này chấp nhận được vì hóa đơn từ máy tính tiền được phép gửi dữ liệu cuối ngày (ND254 Điều 15.3).

### 9.7. Danh tính hóa đơn điện tử theo MST đã đăng ký (vòng sửa bảo mật S5/S6)

`stores.tax_code` do quản trị cửa hàng tự khai, nên không được quyết định hóa đơn điện tử là của ai. Quy tắc:
- Khi mock tiếp nhận (`ACCEPTED`), lưu `einvoice_provider_configs.registered_tax_code` (đã chuẩn hóa, cắt khoảng trắng). Payload `ISSUE`/`ADJUST`, đối chiếu và gửi lại chỉ dùng giá trị này, không đọc `stores.tax_code`. Cửa hàng `ACCEPTED` mà thiếu `registered_tax_code` (dữ liệu cũ) được coi là chưa đăng ký ở mọi nơi (đăng ký lại được, hiển thị `NONE`, không bị khóa MST).
- `PATCH /store`: cửa hàng đã `ACCEPTED` đổi hoặc xóa `tax_code` → 409 `TAX_CODE_LOCKED` (đặt lại đúng giá trị cũ vẫn được). Định dạng MST kiểm ở backend ở cả `PATCH /store` và đăng ký: 10 số, 10 số-3 số, hoặc 12 số, `fullmatch`, chỉ chữ số ASCII (sai → 400 `VALIDATION_FAILED`).
- Chỉ mục unique từng phần `uq_einvoice_provider_configs_tax_code (registered_tax_code) WHERE registration_status = 'ACCEPTED' AND registered_tax_code IS NOT NULL`; đăng ký trùng → 409 `TAX_CODE_TAKEN` (kiểm trước khi gọi mock, và bắt vi phạm unique lúc commit khi hai cửa hàng đăng ký đồng thời). Chỉ mục không lọc theo trạng thái `ACTIVE` của cửa hàng vì chỉ mục từng phần không tham chiếu được bảng khác.
- Audit `EINVOICE_REGISTER` ghi MST trong `after`. Migration `p0f2b4d6e8a0` thêm cột, điền cho dòng `ACCEPTED` từ `stores.tax_code` khi MST đã cắt khoảng trắng đúng định dạng và dài tối đa 20 (bản đăng ký sớm nhất giữ MST khi trùng); dòng `ACCEPTED` không điền được thì chuyển về `registration_status = 'NONE'` (xóa `registered_at`, `registration_ref`) để đăng ký lại; rồi tạo chỉ mục.
- Chống đua với `PATCH /store`: thứ tự khóa `stores` rồi `einvoice_provider_configs` ở cả hai bên (đăng ký: `stores FOR SHARE` rồi config `FOR UPDATE`; `PATCH`: `stores FOR UPDATE` rồi config `FOR SHARE`). Lúc ghi `ACCEPTED`, nếu `stores.tax_code` khác mã đã gửi mock (đổi trong lúc chờ mock) thì rollback và trả 409 `TAX_CODE_LOCKED`.

**Hoãn** (cần xử lý trước khi bật provider thật ở prod):
- Xác minh quyền sở hữu MST (hiện chỉ kiểm định dạng và tính duy nhất): bắt buộc trước khi bật provider ở prod.
- LOW-A: hạn mức gửi lại cho hóa đơn `FAILED` (retry hiện chỉ giới hạn cho `PENDING`).
- LOW-C: giới hạn tần suất đối chiếu theo từng tiến trình (`_recent_calls`), chưa dùng chung nhiều tiến trình.

### 9.6. Service `einvoice-mock`

```
einvoice-mock/
  Dockerfile  requirements.txt (fastapi, uvicorn, sqlalchemy, aiosqlite, pydantic)
  app/main.py            # tạo app, kiểm X-Api-Key, router
  app/config.py          # MOCK_API_KEY, MOCK_DB_PATH=/data/mock.db
  app/db.py  app/models.py   # registrations, invoices, series_counters, fault_profile, request_log
  app/provider/          # vai trò tổ chức cung cấp dịch vụ: nhận, kiểm tra (8A.4), lưu, tra cứu, lô cuối ngày
  app/tax_authority/     # vai trò cơ quan thuế: cấp mã "MOCK-" + băm, mô phỏng tax_system_down
  app/faults.py          # fault-profile 8A.5 + force_majeure
  app/idempotency.py
  tests/                 # 8A.4, 8A.5, idempotency
```

- CSDL riêng là **SQLite** trên volume `einvoice_mock_data`. Lý do: không phải tạo thêm database trong volume Postgres `postax_postgres_data` (volume này là `external`, script khởi tạo không chạy lại), mock không cần đồng thời cao, và `aiosqlite` đã quen trong dự án.
- `docker-compose.yml` thêm service `einvoice-mock` (build `./einvoice-mock`, cổng `${EINVOICE_MOCK_PORT:-8090}:8000`, mạng `postax-net`, env `MOCK_API_KEY`). Backend thêm env `EINVOICE_PROVIDER=MOCK`, `EINVOICE_MOCK_BASE_URL=http://einvoice-mock:8000`, `EINVOICE_MOCK_API_KEY`. Backend **không** `depends_on` mock. `docker-compose.prod.yml` chỉ chạy mock dưới `profiles: ["demo"]`.
- Idempotency: bảng `invoices` có `idempotency_key UNIQUE` và `request_hash`. Cùng khóa, cùng hash → trả nguyên phản hồi lần đầu (kể cả 422). Cùng khóa, khác hash → `409 IDEMPOTENCY_KEY_REUSED`.
- Hợp đồng `POST /v1/invoices` (header `Idempotency-Key`, `X-Api-Key`):
  ```json
  {"store_tax_code":"…","kind":"ORIGINAL","pos_invoice_id":"uuid","pos_invoice_code":"HD000123",
   "sold_at":"2026-11-16T03:00:00Z","seller":{"name":"…","address":"…","tax_code":"…"},"buyer":null,
   "lines":[{"line_no":1,"name":"…","unit":"lon","quantity":"2.000","unit_price":12000,"amount":24000,"vat_reduced":false}],
   "total_amount":24000,"vat_reduction_note":null,"late_reason":null}
  ```
  Phản hồi 201 (lần đầu) hoặc 200 (gửi lại): `{"provider_ref","status":"RECEIVED|ISSUED","series","number","tax_authority_code","issued_at"}`. Từ chối nghiệp vụ trả `422 {"code":"STORE_NOT_REGISTERED|INVALID_CONTENT|ADJUSTMENT_EXCEEDS_ORIGINAL|…","message"}`. Hệ thống cấp mã gián đoạn trả `503 {"code":"TAX_SYSTEM_DOWN","scope","expected_recovery_at"}`.
- `fault_profile.issue_mode`: `INSTANT` (mặc định, cấp mã ngay) hoặc `END_OF_DAY` (giữ `RECEIVED` tới khi gọi `POST /v1/batches/close-day`).
- Ánh xạ trạng thái mock → POS theo spec 8A.3, trừ `ADJUSTED`: bản gốc POS giữ `ISSUED`, dòng `ADJUSTMENT` thành `ISSUED`.

---

## 10. Thứ tự giao việc cho dev-backend

S1 và S6 không phụ thuộc phần nào khác, giao song song được (hai dev). S2 → S3 → S4 → S5 nối tiếp nhau. S7 cần S4 và S6.

| Lát | Nội dung | Tiêu chí nghiệm thu (test được) |
|---|---|---|
| S0 | (Đã làm) gỡ route `/tax/*` cũ | `test_legacy_tax_routes_closed` |
| S1 | `modules/tax/engine/*` (gồm `engine/codes.py`) | `tests/tax/engine/test_engine_golden.py`: 4 ca 5.5 khớp từng đồng; toàn bộ bảng test bổ sung 5.5; `tests/tax/engine/test_engine_purity.py`; test `round_half_up == ledger.round_vnd`; chạy không cần CSDL (`conftest` bỏ dựng CSDL khi mọi test được chọn nằm dưới `tests/tax/engine/`) |
| S2 | Migration 1; model bảng luật; `rules/codes.py` (import lại từ `engine.codes`); `rules/hkd_2026_v1.py` với `RULE_SET_ID` cố định; `rules/repository.py`; `seed_tax_rule_sets` + gọi ở conftest; test so khớp migration với seeder; `tax_categories.industry_code`; `tax.view` vào `ALL_FLAGS`; `services/entitlements.py`; router `/tax` **chỉ có** `GET /tax/rule-sets/current`. **Không** gồm việc xóa `tax_compliance`/`xml_exporter` (4.4, chờ chủ dự án) | `alembic upgrade head` / `downgrade -1` chạy trên bản sao; toàn bộ test cũ xanh; `GET /tax/rule-sets/current` trả 6 ngành, 8 tham số, 2 chương trình, có `source_ref`; ngày không có bộ luật → 404 `TAX_RULE_SET_NOT_FOUND`; 2 bản ACTIVE chồng → 500 `TAX_RULE_SET_AMBIGUOUS`; người không có cờ (MANAGER mặc định) → 403 `PERMISSION_DENIED`; STAFF được cấp `tax.view` → 200; không token → 401 |
| S2b | (Khi chủ dự án đồng ý) dọn module cũ theo 4.4: xóa `tax_compliance`, `xml_exporter`; chuyển `TaxCategoryResponse`; sửa test route cũ | Bộ test xanh; các đường cũ vẫn 404 |
| S3 | Migration `n8d0f2b4c6e8`; `expenses.tax_document` (M9 nhận 3 trường + `ExpenseService.set_tax_document`); `PUT /tax/expenses/{id}/document`; M2 `PATCH` sản phẩm `vat_reduction_status`; M5 chụp `vat_reduction_eligible` ở checkout; **`collector/*`** (doanh thu chế độ `RETURN_DATE`, giá vốn, chi phí kèm `duplicate_document_refs`, digest, `snapshot_check`) | Phiếu chi cũ có `document_type = NONE`; tạo phiếu `OTHER_INCOME` kèm nhóm → 400 `VALIDATION_FAILED`; `POST /expenses` có trường chứng từ mà thiếu `tax.manage` → 403 (kể cả khi là request gửi lại); `PUT` chứng từ với giá trị không đổi → 200, không audit; test collector theo spec 10.2.1–10.2.5; `HOA_DON` thiếu `document_ref` → 400; request gửi lại theo định dạng cũ vẫn trả 200 (hash không đổi); hóa đơn bán sản phẩm `ELIGIBLE` có dòng `vat_reduction_eligible = true`; bộ test M2, M5, M9 xanh |
| S4 | Migration 3 (gồm đổi tên bảng cũ); model; thêm `LEFT JOIN invoice_einvoices` vào biểu thức `is_vat_reduced_20` ở `collector/revenue.py` (bán và trả, mục 6); nối collector (S3) vào `service/inputs.py`; `service/profile.py`, `obligations.py`, `summary.py`; API hồ sơ và tổng quan; cảnh báo `DUPLICATE_DOCUMENT_REF`, `SNAPSHOT_RATE_MISMATCH` | **Bắt buộc:** test `is_vat_reduced_20` chỉ `true` khi dòng `vat_reduction_eligible` **và** hóa đơn có bản gốc `ISSUED` với `vat_reduction_noted = true`. Dòng đủ điều kiện nhưng chưa có hóa đơn điện tử, hoặc hóa đơn `PENDING`/`FAILED`, hoặc `vat_reduction_noted = false` đều ra `false`; dòng trả theo cờ của hóa đơn gốc. Tổng quan đúng với dữ liệu của các test collector S3 (biên múi giờ, `COMBO_PARENT`, cách ly cửa hàng, chi phí bị loại, trả hàng trừ vào quý trả); `UNSUPPORTED_INDUSTRY` khi có dòng `SERVICES_CONSTRUCTION`; 10.2.6: khóa phương pháp 2 năm, `FORCED_OVER_3B` |
| S5 | `service/declarations.py` + API tờ khai (preview, draft, finalize, amend, submitted), audit, mã lỗi 7.5; **khóa kỳ cho M9** (M3: tạo phiếu lùi ngày và hủy phiếu thuộc kỳ đã chốt bị chặn; cùng mẫu khóa ở mục 8) | Tạo phiếu lùi ngày hoặc hủy phiếu thuộc kỳ đã FINALIZED bị chặn; finalize chạy đồng thời với sửa chứng từ không tạo trạng thái lệch; 10.2.7: finalize xong thêm hóa đơn mới thì số đã chốt không đổi, chi tiết báo `source_changed = true`; amend tạo `amendment_no = 1` với `supersedes_id`; hai request tạo DRAFT đồng thời chỉ ra một DRAFT; finalize với hash cũ → 409 `TAX_DRAFT_STALE`; 10.2.8: không có `tax.manage` → 403; `ENFORCE_SUBSCRIPTION_READ_ONLY` + `EXPIRED`: preview 200, tạo DRAFT 403; ca vàng B và D chạy đầu-cuối trên CSDL docker (dữ liệu sinh bằng API) ra đúng số |
| S6 | `einvoice-mock/` + docker-compose | Test của mock: 8A.4 (thiếu nội dung → 422, chưa đăng ký → 422, điều chỉnh vượt giá trị gốc → 422), idempotency (cùng khóa → cùng số hóa đơn; khóa trùng, nội dung khác → 409), `error_rate=100%` → 5xx, `END_OF_DAY` + close-day |
| S7 | `einvoice/*` backend: provider, scanner, worker, retry, registration, list, missing, reconciliation; bật worker trong lifespan | 8A.7.1: provider lỗi 100% → POS bán vẫn 201, chứng từ `PENDING`; tắt lỗi → `ISSUED`, mock chỉ có 1 hóa đơn; 8A.7.2: trả hàng → `ADJUSTMENT` âm `ISSUED`; 8A.7.3: `tax_system_down` rồi phục hồi → hàng đợi tự xả, không trùng, không mất; 8A.7.4: đối chiếu báo lệch khi cố ý thiếu một hóa đơn; 8A.7.5: chưa đăng ký → không tạo bản ghi, có trong `missing`. Có thêm 1 test tích hợp đánh dấu `einvoice_mock`, chạy với container thật |
| S8 | `books/*`, export xlsx (thêm `openpyxl` vào requirements), `opening-inventory` | Cấu trúc cột của từng sổ có test; tổng S1a/S2a khớp `revenue_total` của tờ khai cùng kỳ; file DRAFT có "NHÁP"; đối chiếu tay 2 quý mẫu với cửa hàng demo (spec 10.3) |
| S9 | Nối `ai/data_tools._current_tax_preview` → `tax.service.summary`; báo BA cập nhật RM 6.11, SS 3.1/BR-TAX, DB spec | Test M13: câu hỏi thuế trả số từ M11, chỉ của cửa hàng mình |

Giao diện Android (spec 13 bước 8) duyệt riêng sau S5.

---

## 11. Câu hỏi cho chủ dự án

Mọi câu đều đã có phương án mặc định (cột cuối), nên dev không bị chặn.

| # | Câu hỏi | Ảnh hưởng | Mặc định của ADR |
|---|---|---|---|
| **Q-A** | Dữ liệu đã có sản phẩm nhóm khác `DISTRIBUTION_GOODS` (seed: "Cà phê phin sữa đá" là `SERVICES_CONSTRUCTION`; M2 vẫn cho chọn 4 nhóm). (1) Cách xử lý doanh thu của các dòng này: chặn chốt tờ khai, hay coi luôn là DISTRIBUTION? (2) Có chặn ở M2 không cho chọn nhóm khác `DISTRIBUTION_GOODS` không? Chặn thì phải sửa 1 test M2 (`test_products.py:131-140`) | S4, M2 | (1) Chặn: `UNSUPPORTED_INDUSTRY` mức BLOCKING, kèm danh sách sản phẩm cần đổi nhóm. (2) Không chặn ở M2 trong M11 |
| **Q-I** | Nhóm A của M9 và giá vốn hàng bán cùng cộng vào [10a], có nguy cơ trừ hai lần (mục 3.5). Cấm chọn nhóm A ở phiếu chi M9, hay chỉ cảnh báo? | [10a], S3/S5 | Cho chọn nhóm A, kèm cảnh báo trên màn chứng từ và trong tờ khai quyết toán |
| ~~Q-B~~ | **Đã chốt (bản sửa 1):** `tax.view`/`tax.manage` là cờ quyền, mặc định chỉ ADMIN, ADMIN cấp được cho bất kỳ người dùng nào (kể cả STAFF) | 7.1 | — |
| **Q-H** | Đồng ý xóa module cũ `tax_compliance` và `services/xml_exporter.py` (mục 4.4)? | S2b | Chưa xóa; module vẫn không được mount |
| **Q-C** | Giảm VAT 20% còn khoảng 6 tuần hiệu lực (đến 31/12/2026), và phía POS (giá, biên lai theo ND174 1.3.b) chưa thiết kế. Có đồng ý v1 chỉ làm engine, cờ hồ sơ, đánh dấu từng sản phẩm, ghi chú trên hóa đơn mock, không đổi giá bán hay biên lai, không làm công cụ đặt hàng loạt? | S3, S7 | Có (cờ tắt mặc định) |
| **Q-D** | Hàng trả lại bị ghi hủy (`restock = false`, `WRITE_OFF`): spec bảo trừ toàn bộ giá vốn hàng trả khỏi [10a], còn RM M11-R4 chỉ trừ hàng nhập lại kho. Giá trị hàng hủy có được tính chi phí không? | Quyết toán [10a] | Theo spec: trừ toàn bộ, không tính hàng hủy thành chi phí (thận trọng về thuế) |
| **Q-E** | Khi `EXPIRED`: có cho "ghi nhận đã nộp" (`submitted`) và tạo DRAFT không? (RM 6.11 để `[CẦN DUYỆT]`) | 7.2 | Chặn mọi thao tác ghi; preview, xem, xuất vẫn được |
| **Q-F** | Mục 14.2–14.4 của spec (không chặn bán khi hóa đơn điện tử lỗi; chi phí cũ không chứng từ thì không được trừ; bật mặc định giảm 30% TNCN) có nằm trong lần duyệt v2.3 không? | 9.5, 3.5, 3.1 | Coi là đã duyệt |
| Q-G (nhẹ) | Cửa hàng đã phải đăng ký hóa đơn điện tử nhưng chưa đăng ký: chỉ báo cáo "thiếu", không xếp hàng gửi. Spec 8 quy tắc 1 ghi "REQUIRED hoặc REGISTERED" | 9.2 | Không tạo bản ghi cho tới khi đăng ký được tiếp nhận |

---

## 12. Mâu thuẫn spec với mã/tài liệu; lệch spec có chủ ý

### 12.1. Spec so với mã thật (đã đọc)

| # | Spec ghi | Mã thật | Xử lý |
|---|---|---|---|
| 1 | `ReturnOrderDetail.refund` | Không có cột `refund`. Tiền hoàn của dòng là `return_order_details.amount` (BIGINT, đã theo thành tiền sau giảm); `refund_price` là đơn giá làm tròn để hiển thị; tổng phiếu ở `return_orders.total_refund_amount` | Collector dùng `rd.amount` |
| 2 | `InvoiceDetail.amount` | Có, BIGINT, "thành tiền SAU giảm" (`invoice.py`) | Dùng nguyên |
| 3 | `InvoiceDetail.cost_price × số lượng` | `cost_price` BIGINT là **đơn giá** vốn bình quân lúc bán (`checkout._add_lines`: `cost_price=product.average_cost`); `quantity` NUMERIC(18,3) nên tích có thể lẻ đồng. Dòng `COMBO_PARENT` có `cost_price` mặc định 0 | Nhân theo `Decimal`, chỉ tính `NORMAL`/`COMBO_CHILD`, làm tròn ở [10] |
| 4 | `ReturnOrderDetail.unit_cost` | Có (BIGINT) | Dùng `unit_cost × quantity` |
| 5 | `Invoice.completed_at`, `Invoice.status = COMPLETED` | Có. `InvoiceStatus` chỉ gồm `PENDING_PAYMENT`, `COMPLETED`, `CANCELLED` (hết hạn thì thành `CANCELLED`, không có trạng thái `EXPIRED`). Chỉ `lifecycle.complete_invoice` đặt COMPLETED. Index `ix_invoices_store_completed` có sẵn | Lọc `status = 'COMPLETED'` |
| 6 | `ReturnOrder.return_time`, `status = COMPLETED` | Có. `ReturnStatus`: `PENDING_APPROVAL`, `COMPLETED`, `REJECTED`. Với phiếu chờ duyệt, `apply_return` đặt lại `return_time = now` lúc duyệt. Index `ix_return_orders_store_time` có sẵn | Lọc `COMPLETED`; kỳ = `return_time` |
| 7 | `line_type ∈ {NORMAL, COMBO_CHILD}` | `InvoiceDetail.line_type` dùng enum `InvoiceLineType` (`NORMAL`, `COMBO_PARENT`, `COMBO_CHILD`). `ReturnOrderDetail.line_type` là String không có enum nhưng cùng giá trị | Lọc chuỗi ở cả hai bảng |
| 8 | Tiền `NUMERIC(20,0)` | Toàn bộ mã và SS 4.1 (D2) dùng `BIGINT` | Bảng mới theo spec (D-02); collector ép kiểu về `Decimal` |
| 9 | "Không giữ 4 nhóm cũ, thay qua migration" | `tax_categories` là đích FK của `products`, `invoice_details`, `order_items`; test M2 dùng `SERVICES_CONSTRUCTION`; mã nhóm (`DISTRIBUTION_GOODS`…) khác mã ngành của spec (`DISTRIBUTION`…) | 4.2: giữ dòng, thêm `industry_code`, thôi dùng làm nguồn thuế suất |
| 10 | Bảng `tax_declaration` mới | Đã có bảng `tax_declarations` cũ (model `TaxDeclaration`, quan hệ ở `Store`, `User`, module `tax_compliance`) | 4.3: đổi tên thành `legacy_…` |
| 11 | `tax_profile.tax_code` | `stores.tax_code` đã có | Không thêm cột |
| 12 | Kỳ khai chỉ quý | `stores.tax_filing_period` cho phép `MONTH` (`store/controller.py`, pattern `^(MONTH\|QUARTER)$`) | M11 bỏ qua trường này; đề xuất BA/M1 khóa giá trị về `QUARTER` |
| 13 | `ensure_feature`/gating | Chưa có `ensure_feature`; chỉ có `quota.enforce_limit` (khung trống) và `subscription.ensure_writable` (chỉ chạy khi `ENFORCE_SUBSCRIPTION_READ_ONLY`) | 7.2 |
| 14 | `tax.manage` có sẵn, thêm `tax.view` | `tax.manage` có trong `ALL_FLAGS`, chỉ ADMIN; `tax.view` chưa có | 7.1 |
| 15 | Chi phí M9 "thuộc nhóm B, C…" | `expenses` chưa có nhóm. `type` suy từ `expense_categories.type`, không nằm ở phiếu. Phiếu không sửa được (chỉ hủy), có `request_hash` | 3.5, 7.3: endpoint riêng chỉ đổi 3 trường chứng từ; hash giữ tương thích |
| 16 | `vat_reduction_eligible` trên dòng, `vat_reduction_status` trên sản phẩm | Cả hai chưa có | 3.5 |
| 17 | Engine dùng bảng luật, không dùng snapshot | `checkout` chụp `vat_rate_snapshot`/`pit_rate_snapshot` từ `TaxCategory`; BR-TAX-02 và RM M11-R3 bảo nhóm theo snapshot | Theo spec; snapshot chỉ để kiểm toán (`SNAPSHOT_RATE_MISMATCH`) |
| 18 | `round_vnd` của `ledger.py` | Có (`ROUND_HALF_UP`), nhưng `ledger.py` import SQLAlchemy | Engine dùng bản sao + test so khớp |
| 19 | — | `products/schemas.py:11` import `TaxCategoryResponse` từ `tax_compliance`; `services/__init__.py` export `xml_exporter` | 4.4 |
| 20 | — | `test_legacy_tax_routes_closed.py` kỳ vọng `GET`/`POST /api/v1/tax/declarations` trả 404; khi có route M11 sẽ thành 401 | 4.4 |
| 21 | — | `server.py` lifespan vẫn gọi `seed_tax_categories`; mô tả app còn ghi "Thông tư 40/2021" (văn bản đã bị thay) | Giữ seeder; sửa chuỗi mô tả ở S2 |
| 22 | — | `ai/data_tools._current_tax_preview` trả None, chờ M11 | S9 |
| 23 | Hóa đơn bất biến (I-14), "không sửa bảng Invoice" | DB spec I-14: hóa đơn COMPLETED không bị sửa trường tiền và dòng chi tiết. M8 vẫn cập nhật `returned_quantity` và `return_status` (được phép) | Cột mới `vat_reduction_eligible` không phải trường tiền; M11 không ghi `invoices` |

### 12.2. Lệch spec có chủ ý (ADR quyết, cần BA cập nhật spec)

| # | Spec | ADR | Lý do |
|---|---|---|---|
| L1 | Tên bảng số ít (`tax_rule_set`, `invoice_einvoice`…) | Số nhiều (`tax_rule_sets`, `invoice_einvoices`, `einvoice_outbox` giữ nguyên) | Quy ước dự án |
| L2 | `tax_threshold` (`amount`) | `tax_rule_parameters` (`value`, `unit`) | Cần lưu cả tỷ lệ (15%, 80%) và số ngày (30), tất cả có nguồn |
| L3 | `tax_profile.einvoice_status`, `einvoice_deadline`, `einvoice_registered_at` | Tính khi đọc; sự kiện đăng ký lưu ở `einvoice_provider_configs` (theo cửa hàng, không theo năm) | Không lưu dữ liệu suy ra được; tránh phải có tiến trình ghi trạng thái khi doanh thu vượt mốc |
| L4 | `is_new_business`, `tax_code` trong hồ sơ | Bỏ | Suy ra được / đã có ở `stores` |
| L5 | `invoice_einvoice` 1–1 với Invoice | Thêm `kind`, `return_order_id`, `original_id`; mỗi hóa đơn tối đa một `ORIGINAL` | Hóa đơn điều chỉnh theo từng lần trả (R14) cần bản ghi riêng |
| L6 | `attempt_count`, `next_retry_at` ở `invoice_einvoice`; trạng thái `NEEDS_ADJUSTMENT` | Chỉ ở outbox; `needs_adjustment` là trường tính | Một nguồn sự thật |
| L7 | "Mọi bảng có `store_id`" | Bảng luật dùng chung toàn hệ thống; `tax_declaration_lines` là bảng con | Cùng cách với `tax_categories`, `invoice_details` |
| L8 | Đường dẫn `/tax/profile/{year}`, `/tax/einvoice/...` | `/tax/profiles/{year}`, `/tax/einvoices/...`; thêm `GET /tax/declarations`, `/tax/declarations/{id}`, `/tax/rule-sets/current`, `/tax/einvoices`, `/tax/einvoices/registration`, `/tax/einvoices/reconciliation`, `/tax/opening-inventory/{date}`, `/tax/expenses/{id}/document` | Quy ước danh từ số nhiều; các luồng spec nêu mà chưa có endpoint |
| L9 | `GET /tax/profile` cần `tax.manage` | `GET` chỉ cần `tax.view` (hoặc `tax.manage`) | Tổng quan vốn đã lộ cùng dữ liệu đó |
| L10 | (Đã rút lại) | Giảm 30% làm tròn trên số lũy kế **đã làm tròn** đúng như spec 3.7: `round(PIT_cum × 0,7)` | Chủ dự án chốt spec thắng; engine đã sửa theo |
| L11 | Giảm VAT 20% khi `status = ISSUED` | Như spec; bản gốc không còn bị chuyển sang `NEEDS_ADJUSTMENT` khi có trả hàng | Nhờ L6, điều kiện "ISSUED" không bị mất tạm thời khi đang chờ hóa đơn điều chỉnh |

Tài liệu cũ lỗi thời theo spec (BA sửa, ADR không sửa): RM 6.11 (`TaxData`, `version`/`SUPERSEDED`, mã lỗi `TAX_DATA_*`, kỳ theo `Store.taxFilingPeriod`, "không làm hóa đơn điện tử"); SS BR-TAX-02, 03, 05, 08 (DB spec ghi "không có bảng quy tắc/ngưỡng", `TaxDataLine` hoãn); DB spec I-15, bảng `TaxData`.

---

## 13. NFR và rủi ro

### 13.1. Yêu cầu phi chức năng

| Hạng mục | Mục tiêu |
|---|---|
| `GET /tax/summary` | p95 ≤ 1.000 ms với 50.000 hóa đơn, 150.000 dòng, 2.000 phiếu trả, 5.000 phiếu chi trên một cửa hàng-năm |
| `POST /tax/declarations/preview`, tạo DRAFT | p95 ≤ 2.000 ms với cùng khối lượng; finalize ≤ 3.000 ms |
| `GET /tax/books/*` xlsx, kỳ 366 ngày | ≤ 5 s |
| Bán hàng M5 | M11 không thêm lệnh gọi đồng bộ nào; p95 của M5 không đổi. Nghiệm thu: chốt đơn thành công khi mock tắt |
| Hóa đơn điện tử | Mock khỏe: từ `COMPLETED` đến `ISSUED` p95 ≤ 60 s (chu kỳ 15 s). Sau khi mock gián đoạn, 1.000 chứng từ tồn được xả ≤ 10 phút (50/lượt). Hàng đợi chịu được mock ngừng ≥ 72 h mà không mất chứng từ |
| Đồng thời | 10 thiết bị bán đồng thời / cửa hàng (như M9); 2 người thao tác tờ khai cùng lúc được tuần tự hóa bằng khóa hồ sơ |
| Sao lưu | Như khuyến nghị ADR-M9 12: RPO ≤ 15 phút, RTO ≤ 4 h cho PostgreSQL. Dữ liệu mock không có giá trị pháp lý, mất được: bản ghi gốc là `invoice_einvoices` |
| Ảnh sản phẩm | Không liên quan M11 (giữ 2 MB, WebP ≤ 1600 px của M2) |

### 13.2. Rủi ro

| Rủi ro | Xác suất | Tác động | Biện pháp | Người chịu trách nhiệm |
|---|---|---|---|---|
| Diễn giải luật sai (tạm nộp Q1, thứ tự giảm 30%, VAT quý âm) | cao | vừa | Tham số trong bảng luật; nhãn [D] trên màn hình và file xuất; số tạm nộp chỉ là gợi ý | Chủ dự án / BA |
| Collector đếm sai doanh thu (combo, trả hàng, múi giờ, lẫn cửa hàng) | vừa | cao | Test 10.2 trên CSDL thật; ca B, D chạy đầu-cuối; đối chiếu tay 2 quý | dev-backend, QA |
| Phát hành hóa đơn điện tử trùng khi timeout rồi gửi lại | vừa | cao | `Idempotency-Key = outbox.id`; mock bắt unique; test 8A.7.1, 8A.7.3 | dev-backend |
| Có doanh thu ngành ngoài DISTRIBUTION (đã có trong seed) làm tờ khai bị chặn | cao | vừa | Cảnh báo kèm danh sách sản phẩm; Q-A | Chủ dự án |
| Đổi tên bảng cũ trùng tên constraint/index | vừa | vừa | Khối `DO` duyệt catalog; chạy thử trên bản sao; downgrade | dev-backend |
| `create_all` (test) lệch Alembic (thật) ở partial index, check | vừa | vừa | So lược đồ bằng tay như M9 5.4; test seed. Rủi ro roadmap "`create_all` cạnh Alembic" đã đóng ở server; chỉ còn ở test | dev-backend |
| Dữ liệu luật ở hai nơi (migration 1 và `rules/hkd_2026_v1.py`) lệch nhau | thấp | vừa | Cùng `RULE_SET_ID` cố định; test so khớp migration với seeder và với bảng 3.1; review chéo | dev-backend |
| Bí mật mặc định (`EINVOICE_MOCK_API_KEY`) lọt vào môi trường thật | thấp | vừa | Không có giá trị mặc định khi `production` (BR-SEC-04); mock chỉ ở profile `demo` | dev-backend |
| Giảm VAT 20% hết hạn trước khi làm xong | cao | thấp | Cờ tắt mặc định; engine vẫn hỗ trợ; Q-C | Chủ dự án |
| Chi phí lùi ngày (M9 cho lùi 30 ngày) làm đổi số liệu quý đã chốt | vừa | thấp | Số đã chốt bị đóng băng; `source_changed` + `SOURCE_CHANGED_AFTER_FINALIZE` gợi ý khai bổ sung | dev-backend |
| Webhook đối soát cũ, refresh token còn trường rỗng (rủi ro roadmap) | — | — | Không liên quan M11 | — |

**Rủi ro cao nhất cần nêu trong kết luận:** (1) diễn giải pháp lý ở các điểm [D] của spec. Số liệu chỉ là ước tính, hộ kinh doanh chịu trách nhiệm số khai. (2) Phát hành hóa đơn điện tử trùng. Đã giảm bằng idempotency hai đầu và kiểm bằng test 8A.7.

---

## 14. Hệ quả

- **Lợi ích:** engine thuần nên 4 ca vàng chạy không cần CSDL, tái lập được từ `inputs_hash`. Bán hàng tách hẳn khỏi hóa đơn điện tử, mock hỏng không ảnh hưởng quầy. Tham số luật đổi được mà không sửa mã.
- **Chi phí:** 3 migration, 10 bảng mới, 6 cột mới; một container mới; độ trễ phát hành hóa đơn điện tử khoảng một chu kỳ worker; thêm `openpyxl`.
- **Module bị ảnh hưởng:** M5 (một trường chụp ở `checkout`), M9 (3 trường, `set_tax_document`, hash), M2 (`vat_reduction_status`), M1 (cờ `tax.view`), M13 (công cụ thuế), `app/server.py` (router, worker), `tests/conftest.py` (seed luật), test route cũ.
- **Việc tiếp:** BA cập nhật spec theo 12.2, RM 6.11, SS 3.1/BR-TAX, DB spec; chủ dự án trả lời các câu còn mở ở mục 11; designer làm màn hình theo spec 9 sau S5.
- **Checklist phát hành:** chỉ bật `ENFORCE_SUBSCRIPTION_READ_ONLY` khi M12 đã có gói thật (trước đó mọi cửa hàng là TRIAL); đặt `EINVOICE_MOCK_API_KEY` riêng cho từng môi trường; Android gửi đủ trường khi `PUT /tax/profiles/{year}`; tên bảng tồn đầu kỳ cuối cùng là `tax_opening_inventory_items`.
