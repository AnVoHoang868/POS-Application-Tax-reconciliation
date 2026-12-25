# Benchmark: how Vietnamese POS / e-invoice software handles the 20% reduction of the VAT percentage rate (NQ 204/2025/QH15, NĐ 174/2025/NĐ-CP, to 31/12/2026) for hộ kinh doanh on percentage-of-revenue

Source-type labels: [VD] vendor documentation (help center), [VB] vendor marketing blog, [GOV] government/official Q&A, [3P] third-party/portal. Research date 2026-12-13. Search-engine summaries were cross-checked by fetching pages where noted; claims only seen in snippets are flagged.

## 1. Which vendors have a "giảm 20% mức tỷ lệ %" option, and is it per invoice / per product / per period / automatic?

### Takeaway
Only MISA (meInvoice, MISA eShop) has clearly documented, purpose-built UI: a tick on the invoice (per invoice) that adds a "Tiền thuế được giảm" column, plus on eShop a store default and a per-product override. KiotViet documents only a tick tied to the "Áp dụng giảm thuế" setting whose documented effect is on "Thu khác"/VAT-labelled lines (not the 20% maths). For Sapo, SePay, VNPT, Viettel S-Invoice (beyond KiotViet connector), Easyinvoice, ihoadon, FPT, Bkav, Haravan/iPOS, Odoo I found nothing documenting a 20% option. No vendor page I fetched documents an automatic 31/12/2026 cut-off in the UI; the only dates are in descriptive text.

### Cited Findings
- MISA meInvoice (web): on the sales-invoice (hóa đơn bán hàng) screen the user ticks "Áp dụng Nghị quyết giảm thuế"; the program adds a column "Tiền thuế được giảm"; user enters name, quantity, unit price and "% Tính thuế"; the program computes the reduced tax per line and the total payable. Existing sales-invoice template can be kept. Scope text: 01/07/2025 to 31/12/2026. No settings switch, no automatic date cut-off described. [VD] — [Help meInvoice web](https://helpv4.meinvoice.vn/kb/web-phat-hanh-hoa-don-ap-dung-nghi-quyet-204-2025-qh15/)
- MISA meInvoice (mobile): same tick; formula per item = Tiền hàng × % Tính thuế × 20%; same flow for invoices without code and cash-register invoices. For direct-method tickets without pre-printed face value: tick the option, pick "Tỷ lệ % thuế GTGT trên doanh thu" (2% for service/other tickets, 3% for transport tickets), enter total before reduction, program shows reduced tax and total. [VD] — [Help meInvoice mobile](https://helpv4.meinvoice.vn/kb/mobile-phat-hanh-hoa-don-ap-dung-nghi-quyet-204-2025-qh15/)
- MISA eShop (retail POS, direct tax method): three layers. (1) Store default: Thiết lập > Thuế và Hóa đơn > Thuế > turn on "Áp dụng giảm thuế". (2) Per product: field "Thuế/Giảm thuế theo quy định" = "Có giảm thuế" or "Không giảm thuế", overrides default. (3) At sale: cashier ticks "Áp dụng giảm thuế GTGT" and the software shows reduced tax per the product's setting. Combos follow component products if "Xuất hóa đơn VAT theo hàng hóa thành phần" is on. Setting changes affect only documents created after the change; completed orders unaffected. Page gives no formula example, no receipt rendering, no rounding rule, no explicit end date. [VD] — [Help eShop](https://helpeshop.misa.vn/kb/thiet-lap-giam-thue-theo-tung-hang-hoa-theo-phuong-phap-tinh-thue-truc-tiep-tren-may-tinh)
- MISA accounting (AMIS) purchase side: for direct-method units receiving a sales invoice, the user types the post-reduction amount in Thành tiền; VAT rate columns stay blank; a "Thuế GTGT được giảm" field is filled only in that case. No checkbox, no cut-off date described on the page. [VD] — [Helpact MISA](https://helpact.misa.vn/?p=102331)
- KiotViet: connector docs (Viettel S-Invoice, FPT eInvoice, MISA meInvoice) describe a checkbox in the direct-tax-method flow. Documented effect: if a "Thu khác" line has a name/code containing "VAT", unchecked = issuance fails with "invalid invoice template" (Viettel/FPT) or must use a VAT-invoice template (MISA); checked = that line is dropped (Viettel/FPT) or treated as a service-fee surcharge (MISA). The pages fetched do not mention 20% or compute the reduction. A search-engine summary labelled the box "Áp dụng giảm thuế theo Nghị quyết 204/2025/QH15" but I could not confirm that wording on the fetched pages. [VD] — [KiotViet–Viettel](https://www.kiotviet.vn/huong-dan-su-dung-kiotviet/retail-hoa-don-dien-tu/ket-noi-hoa-don-dien-tu-viettel-sinvoice/); [KiotViet–MISA](https://www.kiotviet.vn/huong-dan-su-dung-kiotviet/ket-noi-hoa-don-dien-tu-web-fnb/misa-meinvoice/)
- Sapo: blog states the rule (5% -> 4%, 3% -> 2.4%, note mandatory, Thành tiền = pre-reduction, Cộng tiền hàng = post-reduction) but explicitly describes no Sapo feature/setting for it. [VB] — [Sapo blog](https://www.sapo.vn/blog/giam-thue-vat-2025)
- Per-line vs per-invoice: MISA meInvoice computes per line (formula above). MISA's marketing example computes on the whole invoice (30,000,000 × 5% = 1,500,000; reduced 300,000). [VD] + [VB] — [meInvoice article](https://www.meinvoice.vn/tin-tuc/13947/xuat-hoa-don-giam-thue-gtgt-theo-nd44-nq101/)
- Date cut-off: policy period 01/07/2025-31/12/2026 is stated in help text (meInvoice web, mobile); eShop's "cut-off" is only about when setting changes apply to documents. One MISA table elsewhere said 31/12/2025, conflicting with the rest (search-snippet, unverified). [VD]

### Inferences
- Three realistic designs exist: per-invoice tick (meInvoice), store default + per-product flag + per-sale tick (eShop), and nothing/implicit (most others). A backend "with no switch" is closest to making eShop's per-product flag always on, keyed by date.
- None documents an automatic stop at 01/01/2027; vendors appear to rely on the user un-ticking, so a date-driven rule would be an improvement over benchmarks.

### Gaps
- No documentation found for SePay eInvoice, VNPT Invoice, Viettel S-Invoice native UI, Easyinvoice, ihoadon, FPT eInvoice, Bkav eHoadon, Haravan, iPOS, Odoo. Absence of results is not proof of absence; may be behind logins.
- KiotViet's actual 20% computation not documented in pages fetched.
- Whether any product computes revenue reports before/after reduction: not documented anywhere I found.

## 2. Documented instructions: fields filled, per-line amount, rounding

### Takeaway
The layout convention is consistent across MISA, Sapo, VCCI-sourced guides: Thành tiền = full pre-reduction amount; "Cộng tiền hàng hóa, dịch vụ" = amount after deducting the reduction; an obligatory note line. The reduction equals 20% x percentage rate x revenue. Rounding is documented nowhere.

### Cited Findings
- Layout: Thành tiền shows the value before reduction; Cộng tiền hàng hóa, dịch vụ shows the value after reduction; note on a separate line; thuế suất not filled. [VB] — [MISA meInvoice](https://www.meinvoice.vn/tin-tuc/13947/xuat-hoa-don-giam-thue-gtgt-theo-nd44-nq101/); same layout restated by [Sapo blog](https://www.sapo.vn/blog/giam-thue-vat-2025) [VB]
- Example (MISA, written for a company but quoted as the household/percentage method): invoice 30,000,000, rate 5%: VAT 1,500,000; reduction 300,000; Cộng tiền hàng 29,700,000. Note text: "Đã giảm 300.000đ tương ứng 20% mức tỷ lệ % để tính thuế giá trị gia tăng theo Nghị quyết số 204/2025/QH15". [VB] — [meInvoice](https://www.meinvoice.vn/tin-tuc/13947/xuat-hoa-don-giam-thue-gtgt-theo-nd44-nq101/)
- Rate examples after reduction: 5% -> 4%, 3% -> 2.4%, 2% -> 1.6%, 1% -> 0.8%. [VB] — [Sapo](https://www.sapo.vn/blog/bieu-thue-vat); [search summary of 3P pages, rates only]
- Omitting the note may make the invoice invalid on review (Sapo claim, not tied to a legal citation). [VB] — [Sapo](https://www.sapo.vn/blog/giam-thue-vat-2025)
- Mẫu 01 Phụ lục III of NĐ 174: reduced goods/services are declared separately and filed with the VAT return of the period. [VB] — [MISA SME](https://sme.misa.vn/345453/nghi-dinh-174-ve-giam-thue-gtgt/)
- Mixed invoices: MISA says issue separate invoices for reduced vs non-reduced goods (this appears under the credit-method section; for percentage-method only "state the amount reduced"). [VB] — [MISA SME](https://sme.misa.vn/345453/nghi-dinh-174-ve-giam-thue-gtgt/)
- Rounding: no page (meInvoice web/mobile, eShop, MISA SME, Sapo) states a rule. meInvoice computes per line. [VD/VB]

### Inferences
- Because meInvoice sums per-line reductions (Tiền hàng × % × 20%) while the example is invoice-level, per-line vs per-invoice rounding can differ by a few đồng; no vendor rule to copy, so the project must choose and document one (e.g., round each line to whole VND, invoice reduction = sum of lines, keeping Cộng tiền hàng = Thành tiền total − reduction).
- Note: the 20% reduction is a reduction of VAT *payable* (not of the price the customer pays in a strict sense); MISA's layout nevertheless puts the reduced figure in the Cộng tiền hàng line, which is the documented form for the household invoice.

### Gaps
- No Easyinvoice/VNPT/Bkav/FPT instructions with screenshots found.
- No documented rounding rule.

## 3. Hộ dưới 1 tỷ (không chịu thuế) and hộ vượt ngưỡng giữa năm

### Takeaway
No vendor documentation found on how the software behaves for households under the VAT threshold or crossing it mid-year. Official Q&A on exactly these questions exists on the MoF portal but its answers are images and were not readable.

### Cited Findings
- A MoF portal Q&A page (dated 16/10/2026) poses: a hộ that started in 08/2026, expecting 2026 revenue under 1 tỷ, using e-invoices and VAT 10% for codes 4620/4722, claiming the 20% reduction, and citing NĐ 141/2026/NĐ-CP (under 1 tỷ not subject to VAT): does the reduction still apply and how to invoice? Another question: cumulative revenue passing 3 tỷ in 07/2026 - may it keep the percentage method for 2026; threshold said to rise to 10 tỷ from 01/01/2027. Answer text was not available (images). [GOV] — [MoF portal](https://portal.mof.gov.vn/hoidapcstc/home/cthoidap/166567)
- Threshold history (secondary reports): NĐ 68/2026/NĐ-CP set the VAT-exempt threshold at 500 million; NĐ 141/2026/NĐ-CP raised it to 1 tỷ. [3P search summary; MISA article cites 500 million for the earlier regime] — [MISA meInvoice](https://www.meinvoice.vn/?p=42595) (500 million, marketing blog)
- MISA eShop marketing promotes its free software for households under the threshold; no description of reduction behaviour. [VB]

### Inferences
- If a household owes no VAT, there is no VAT to reduce, so a "reduction" line is logically moot; this is my inference, unconfirmed by any source. The backend should therefore apply reduction only when the household is in the VAT-payable regime for the period, and decide mid-year crossing by the legal rule (needs verifying in NĐ 141/2026).

### Gaps
- Vendor behaviour for under-1-tỷ and mid-year crossing: not documented.
- MoF answers not readable.

## 4. Revenue reports before/after reduction; rounding conventions with typical numbers

### Takeaway
No vendor documentation found for reports showing revenue before vs after the reduction; the only report-related statement is the legal requirement to declare reduced goods separately on Mẫu 01 Phụ lục III.

### Cited Findings
- eShop shows the "reduced tax" value at sale per product setting (UI), but report behaviour is not described. [VD] — [Help eShop](https://helpeshop.misa.vn/kb/thiet-lap-giam-thue-theo-tung-hang-hoa-theo-phuong-phap-tinh-thue-truc-tiep-tren-may-tinh)
- Separate declaration of reduced revenue on Mẫu 01 PL III. [VB] — [MISA SME](https://sme.misa.vn/345453/nghi-dinh-174-ve-giam-thue-gtgt/)
- Typical numbers: see sections 1-2 (30,000,000 at 5% -> 300,000 reduction). Sapo/others give only rate examples.

### Inferences
- A POS should store both gross revenue and per-line reduction amount to supply Mẫu 01 PL III; vendors' per-line "Tiền thuế được giảm" column supports the same storage model.

### Gaps
- No vendor report documentation, no rounding examples, nothing on Odoo localization, Haravan, iPOS, Bkav, FPT, VNPT, Easyinvoice, ihoadon, SePay.
- Caveat: MISA is also seller of the software it describes (marketing bias); several tax-practitioner sites named in the brief (ketoanthienung, manaboxvietnam, topa, smarttax) were not reached in this pass.
