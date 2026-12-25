---
name: vp-sequence-diagram
description: >-
  Generate clean, Visual-Paradigm-ready UML Sequence Diagram Simple XML files for PosTax
  use cases (one use case per diagram, imported incrementally), strictly following BCE OOP
  encapsulation (like bai2_tkhttt) and real backend/frontend codebase logic. Use when asked
  to build, refactor, or fix any UC1..UC6 sequence diagram XML or VPP/PNG export.
---

# Visual Paradigm Sequence Diagram Builder (`vp-sequence-diagram`)

Use this skill whenever creating or updating a UML Sequence Diagram (`*.xml`, `*.vpp`, `*.png`) for any PosTax Use Case (`UC1`–`UC6`).

## Core Rules (Non-Negotiable)
1. **One Use Case = One Diagram, One XML at a time**: Export only the requested UC to `D:\dowloads\tailieu\nam5\baocaodoan\tuantu_vp\single_xml\UC<n>_<Name>.xml` with a unique ID prefix (`U1`, `U2`, ..., `U6`). Wait for user review before moving to the next UC.
2. **Zero Merged Lifelines**: Never merge classes with `/`. Every Screen, Controller, Service, and Aggregate Entity gets its own lifeline.
3. **Strict BCE Encapsulation + Real Code Alignment**: Before writing a single lifeline or message, read the actual backend (`backend/app/modules/<mod>/`) and frontend (`frontend/app/src/main/.../ui/feature/<mod>/`, `data/remote/api/`) files, plus [vp-xml-and-postax-conventions.md](./references/vp-xml-and-postax-conventions.md).
4. **Minimal Fragments (`loop` & `alt` only where needed)**: Avoid tiny 2-line `opt` boxes (`[if]`); annotate `[nếu có]` inline instead so diagrams stay compact and readable.

## Workflow

1. **Audit Code & Scenario**:
   - Inspect the corresponding scenario in `D:\dowloads\tailieu\nam5\baocaodoan\KichBan_6_UseCase_PosTax.md`.
   - Read the exact frontend ViewModel/Screen/ApiService and backend `controller.py` / `service.py` / models to collect true endpoints, method signatures, locking order, and Aggregate Entities.
2. **Design Lifelines & Flow (Style chuẩn TKHTTT gọn)**:
   - Separate into `actor` → `boundary` → `control` → encapsulated `entity`.
   - Use **1 `<<control>>` (`...Controller`) per module** instead of duplicating `Controller` + `Service` wrapper layers; keep specialized non-CRUD controls (`EinvoiceScanner`, `EinvoiceWorker`, `AiPiiMasker`, `AiGraph`, `PgVectorRetriever`, `LLMClient`).
   - Every `Boundary` calls a `Control` (`gọi`), never touching an `Entity` directly.
   - Keep **message captions strictly concise (NO HTTP URLs, NO status codes, NO DTOs, NO parameters)**:
     - `Boundary -> Boundary`: `gọi đến`
     - `Boundary -> Control` / `Control -> Control`: `gọi`
     - `Control -> Entity`: `gọi` (đọc) / `lưu csdl` (ghi)
     - **Self-call nghiệp vụ & truy vấn CHỈ đặt trên `Control`**: mọi hàm xử lý/truy vấn (`getAllProducts()`, `validateVoucher()`, `checkout()`, `deductStock()`, `consumeVoucher()`, `finalizeDeclaration()`, ...) chạy trên `Controller`/Control tương ứng; khi xử lý trên thực thể khác thì **Controller chính gọi Controller phụ** (`Controller -> Controller`).
     - **Self-call trên `Entity` CHỈ gồm 2 dạng thuần dữ liệu (Kiểu B)**:
       - Khi ghi / lưu CSDL (`lưu csdl`): **`save()`**.
       - Khi truy vấn trả về thực thể (`gọi`): gọi tên thực thể dạng camelCase **`<tenEntity>()`** (ví dụ `product()`, `invoice()`, `voucher()`, `taxDeclaration()`...). Tuyệt đối KHÔNG đặt hàm nghiệp vụ hay `get...()`/`find...()` trên `Entity`.
     - **Return arrows**: `trả về` / `trả về dữ liệu`; returning to `Actor`: `hiển thị` / `hiển thị thông tin ...`.
3. **Generate XML via Shared Builder**:
   - Import `SeqDiagramBuilder` and `write_and_export` from [vp_seq_builder.py](./scripts/vp_seq_builder.py) in a UC generator script.
   - Use `begin_act()` / `end_act()` on every lifeline interaction; keep `src_act` and `dst_act` populated on all messages.
   - Run `write_and_export(d, "UC<n>_<Name>.xml", "UC<n>_<Name>.vpp", "BieuDoTuanTu_<Name>.png")`.
4. **Mandatory Verification (Code + Visual)**:
   - Check XML counts: number of `<Line Cap=` and `<MasterView><Message` tags MUST equal `d.seq_no` (`Messages count`).
   - Slice the generated `.png` into 1:1 tiles (~1400×1200 px) in scratch and inspect them visually via `read_file` to confirm:
     - All solid arrows, dashed return arrows, and self-call loops render cleanly.
     - No message caption collides with adjacent lifelines (`adjust gap_after`).
     - No `[guard]` or pentagon tag overlaps an activation bar (`pad_left >= 26`) or overflows on the right (`adjust pad_right`).
     - Consecutive fragments have `>= 36 px` vertical separation.
5. **Instruct User on Clean VP Import**:
   - Remind the user to delete any previous version of that UC's diagram/models in their open VP project before running **Project > Import > XML...** on `UC<n>_<Name>.xml`.
