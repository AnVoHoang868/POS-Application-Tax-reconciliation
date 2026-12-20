"""Demo bank statement for the M10 import screen: an .xlsx laid out like a VietinBank statement whose lines hit every
reconciliation case (khớp, chuyển thừa, chuyển thiếu, sửa nội dung, xác nhận tay, chuyển sau khi hết hạn, chuyển hai
lần, tiền không phải doanh thu, tiền ra).

The statement covers the days since the last imported statement of the account: every VietQR payment the cashier
confirmed by hand in those days comes back as a bank line (tools/seedgen leaves the last 4 days unverified), the money
in and out of the account's ledger in those days is copied over, and a few bank-only lines are added. With the seed
data that is 50-100 lines. Build the file right before the demo (from backend/, with the project virtualenv):

    POSTAX_API=https://api.postax.app POSTAX_EMAIL=... POSTAX_PASSWORD=... \\
        /home/anvo/POSTAX/.venv/bin/python -m tools.demo_statement --create --push

--create  first makes 6 VietQR invoices (5 left waiting, 1 confirmed by hand). Waiting invoices are cancelled after
          `pending_payment_timeout_minutes` (15 by default): import the file before that.
--push    copies the file to the phone's Download folder with adb.
The tool then asks the server for an import preview (dry run, nothing is saved) and checks the counts against what
each line should give. Account numbers are written into the file but never printed.
"""
from __future__ import annotations

import argparse
import json
import random
import shutil
import string
import subprocess
import unicodedata
from collections import Counter
from dataclasses import dataclass
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Optional

import httpx
from openpyxl import Workbook
from openpyxl.styles import Alignment, Font

from app.core.ids import new_uuid7
from tools.sepay_sandbox import fail, ok, postax

API = "/api/v1"
VN_TZ = timezone(timedelta(hours=7))
HEADER_ROW = 21  # VietinBank: account block above, Vietnamese header on row 21, English header on row 22
# 0-based columns of this layout, sent with the preview so a mapping saved for another file layout is not used
MAPPING = {"header_row": HEADER_ROW, "date": 1, "description": 2, "debit": 3, "credit": 4, "balance": 5, "reference": 9}
HEADERS_VI = ["STT ", "Ngày giao dịch", "Nội dung giao dịch", "Ghi Nợ", "Ghi Có", "Số dư cuối", "Số tài khoản đối ứng",
              "Tên tài khoản đối ứng", "Ngân hàng đối ứng", "Mã giao dịch"]
HEADERS_EN = ["No", "Transaction date", "Transaction details", "Debit", "Credit", "Balance", "Corresponsive account",
              "Corresponsive name", "Corresponsive bank", "Reference No"]
WIDTHS = [12, 34, 50, 27, 27, 32, 39, 37, 36, 35]
RESULT_KEYS = {"MATCHED": "matched", "MANUAL_CONFIRMED": "manual_confirmed", "UNDERPAID": "underpaid",
               "OVERPAID": "overpaid", "UNMATCHED": "unmatched"}
CREATED_INVOICES = 6
MAX_MANUAL = 80  # hand-confirmed payments put on one statement (the newest ones)
BANKS = ["NH TMCP NGOAI THUONG VIET NAM", "NH TMCP QUAN DOI", "NH TMCP KY THUONG VIET NAM", "NH TMCP A CHAU"]
PEOPLE = ["NGUYEN VAN BINH", "TRAN THI MAI", "LE VAN CUONG", "PHAM THI DUNG", "HOANG VAN EM", "VU THI HANH",
          "DANG VAN KHOA", "BUI THI LAN"]
# Ledger money of the account that also shows on the bank statement (VietQR payments come from the unverified list)
LEDGER_LINES = {
    "TRANSFER_IN": ("NOP TIEN MAT VAO TAI KHOAN", "Nộp tiền mặt từ két: không phải doanh thu; xử lý: Không phải doanh thu, lý do Chuyển nội bộ"),
    "INCOME_IN": ("CT DEN", "Khoản thu khác đã ghi sổ; xử lý: Ghi thu khác"),
    "TRANSFER_OUT": ("RUT TIEN MAT", "Tiền ra: rút về két, chỉ lưu"),
    "SUPPLIER_PAYMENT_OUT": ("TT TIEN HANG", "Tiền ra: trả nhà cung cấp, chỉ lưu"),
    "IMPORT_PAYMENT": ("TT TIEN HANG", "Tiền ra: trả tiền nhập hàng, chỉ lưu"),
    "EXPENSE_OUT": ("THANH TOAN", "Tiền ra: chi phí, chỉ lưu"),
    "REFUND_OUT": ("HOAN TIEN KHACH", "Tiền ra: hoàn tiền khách, chỉ lưu"),
}


@dataclass
class Line:
    when: datetime  # Vietnam time
    content: str
    amount: int
    credit: bool
    expected: str  # reconciliation result of a money-in line, "" for money out
    note: str  # what to show and do in the demo
    party: tuple[str, str, str] = ("", "", "")  # counterpart account, name, bank
    ref: str = ""


def vnd(amount: int) -> str:
    return f"{amount:,}"


def ascii_upper(text: str) -> str:
    """Bank statements carry no diacritics: "Nộp tiền" -> "NOP TIEN"."""
    folded = unicodedata.normalize("NFD", text.replace("đ", "d").replace("Đ", "D"))
    return "".join(ch for ch in folded if unicodedata.category(ch) != "Mn").upper()


def random_ref(when: datetime) -> str:
    tail = "".join(random.choices(string.ascii_uppercase + string.digits, k=7))
    return f"{random.randint(100, 999)}C{when:%y%j}{tail}"


def random_party() -> tuple[str, str, str]:
    return str(random.randint(10**9, 10**13 - 1)), random.choice(PEOPLE), random.choice(BANKS)


def vn(moment: str) -> datetime:
    return datetime.fromisoformat(moment.replace("Z", "+00:00")).astimezone(VN_TZ).replace(microsecond=0)


# ------------------------------------------------------------------ đọc dữ liệu cửa hàng (chỉ đọc)
def pages(client: httpx.Client, path: str, params: dict) -> list[dict]:
    items, cursor = [], None
    while True:
        page = ok(client.get(path, params={**params, **({"cursor": cursor} if cursor else {})}))
        items += page["items"]
        cursor = page.get("next_cursor")
        if not cursor:
            return items


def qr_account(client: httpx.Client, unverified: list[dict]) -> dict:
    """The VietQR account with the most hand-confirmed payments waiting for a statement (the seed's bank account)."""
    options = [o for o in ok(client.get(f"{API}/pos/payment-options")) if o.get("supports_qr")]
    if not options:
        fail("cửa hàng chưa có tài khoản ngân hàng nhận VietQR (cần mã ngân hàng và số tài khoản).")
    waiting = Counter(u["account_id"] for u in unverified)
    chosen = max(options, key=lambda o: waiting[o["id"]])  # max keeps the first option on a tie
    return ok(client.get(f"{API}/accounts/{chosen['id']}"))


def invoices(client: httpx.Client, status: str, limit: int) -> list[dict]:
    """Invoices with their payments. Opening a waiting invoice that is overdue cancels it, as the app does."""
    items = ok(client.get(f"{API}/pos/invoices", params={"status": status, "limit": limit}))["items"]
    return [ok(client.get(f"{API}/pos/invoices/{item['id']}")) for item in items]


def transfers(invoice: dict, account_id: str, status: str) -> list[tuple[dict, dict]]:
    return [(invoice, p) for p in invoice["payments"]
            if p.get("transfer_code") and p["account_id"] == account_id and p["status"] == status]


def already_matched(client: httpx.Client, account_id: str) -> Optional[tuple[str, int]]:
    """Transfer code and amount of a payment a bank line has already settled (for the double transfer)."""
    items = ok(client.get(f"{API}/reconciliation", params={"result": "MATCHED", "account_id": account_id, "limit": 5}))
    for item in items["items"]:
        detail = ok(client.get(f"{API}/reconciliation/{item['reconciliation']['id']}"))
        if (detail.get("payment") or {}).get("transfer_code"):
            return detail["payment"]["transfer_code"], item["amount"]
    return None


def ledger(client: httpx.Client, account_id: str, since: datetime) -> list[dict]:
    """Ledger rows of the account from `since` (VN day), oldest first."""
    rows, cursor = [], None
    while True:
        params = {"from": since.date().isoformat(), "limit": 200, **({"cursor": cursor} if cursor else {})}
        page = ok(client.get(f"{API}/accounts/{account_id}/transactions", params=params))
        rows += page["items"]
        cursor = page.get("next_cursor")
        if not cursor:
            return sorted(rows, key=lambda r: r["occurred_at"])


def statement_time(client: httpx.Client, account_id: str) -> Optional[datetime]:
    """Time of the latest bank line already imported for the account (None if it never had a statement)."""
    accounts = ok(client.get(f"{API}/reconciliation/dashboard"))["accounts"]
    found = next((a.get("statement_time") for a in accounts if a["account_id"] == account_id), None)
    return vn(found) if found else None


def manual_since(client: httpx.Client, account_id: str, since: datetime) -> list[dict]:
    """VietQR payments confirmed by hand after `since`. The unverified-payments API only lists them after the
    48 h grace time, so the completed VietQR invoices of those days are read instead."""
    found = []
    params = {"status": "COMPLETED", "payment_method": "VIETQR", "from": since.date().isoformat(), "limit": 100}
    for item in pages(client, f"{API}/pos/invoices", params):
        invoice = ok(client.get(f"{API}/pos/invoices/{item['id']}"))
        for pay in invoice["payments"]:
            if (pay["account_id"] == account_id and pay.get("transfer_code") and pay["status"] == "CONFIRMED"
                    and pay.get("confirmation_source") == "MANUAL" and vn(pay["confirmed_at"]) > since):
                found.append({"transfer_code": pay["transfer_code"], "payment_amount": pay["payment_amount"],
                              "confirmed_at": pay["confirmed_at"], "invoice_code": invoice["invoice_code"]})
    return sorted(found, key=lambda f: f["confirmed_at"])


def create_invoices(client: httpx.Client, account: dict) -> list[dict]:
    """6 waiting VietQR invoices of 1 item each, then the last one confirmed by hand (cashier saw the transfer)."""
    products = ok(client.get(f"{API}/products", params={"limit": 200, "business_status": "ON_SALE"}))["items"]
    sellable = [p for p in products if p.get("product_type") == "GOODS" and not p.get("track_expiry")
                and not p.get("track_warranty") and float(p.get("stock_quantity") or 0) >= 1
                and 10_000 <= p["selling_price"] <= 2_000_000]
    if len(sellable) < CREATED_INVOICES:
        fail(f"cần ít nhất {CREATED_INVOICES} sản phẩm còn hàng (giá 10.000–2.000.000) để tạo hóa đơn demo.")
    made = []
    for product in random.sample(sellable, CREATED_INVOICES):
        made.append(ok(client.post(f"{API}/pos/checkout", json={
            "id": str(new_uuid7()), "items": [{"product_id": product["id"], "quantity": "1"}],
            "payments": [{"id": str(new_uuid7()), "method": "VIETQR", "account_id": account["id"],
                          "amount": product["selling_price"]}],
        }), 201))
    last = made[-1]
    payment = next(p for p in last["payments"] if p.get("transfer_code"))
    made[-1] = ok(client.post(f"{API}/pos/invoices/{last['id']}/payments/{payment['id']}/confirm",
                              json={"note": "Khách đưa màn hình chuyển khoản (demo)"}))
    return made


# ------------------------------------------------------------------ dựng các dòng sao kê
def build_lines(pending: list[tuple[dict, dict]], manual: list[dict], expired: list[tuple[dict, dict]],
                matched: Optional[tuple[str, int]], ledger_rows: list[dict],
                now: datetime) -> tuple[list[Line], list[str]]:
    lines: list[Line] = []
    missing: list[str] = []
    clock = iter(now - timedelta(minutes=12 - i) for i in range(12))

    def money_in(content: str, amount: int, expected: str, note: str, when: Optional[datetime] = None) -> None:
        lines.append(Line(when or next(clock), content, amount, True, expected, note, random_party()))

    def ft() -> str:
        return str(random.randint(10**11, 10**12 - 1))

    # Every hand-confirmed transfer comes back from the bank a little before the cashier confirmed it
    for item in manual:
        when = vn(item["confirmed_at"]) - timedelta(seconds=random.randint(20, 150))
        content = random.choice([f"CT DEN:{ft()} {item['transfer_code']} chuyen tien",
                                 f"{item['transfer_code']} CK mua hang",
                                 f"MBVCB.{random.randint(10**7, 10**8 - 1)}.{item['transfer_code']}.CT tu tai khoan"])
        money_in(content, item["payment_amount"], "MANUAL_CONFIRMED",
                 f"Thu ngân đã xác nhận tay {item['invoice_code']}: sao kê xác nhận lại, không ghi sổ lần hai", when)
    if not manual:
        missing.append("không có khoản xác nhận tay nào đang chờ sao kê")

    cases = ["exact", "spaced", "over", "under", "edited"]
    for case, (invoice, payment) in zip(cases, pending):
        code, amount, number = payment["transfer_code"], payment["payment_amount"], invoice["invoice_code"]
        if case == "exact":
            money_in(f"CT DEN:{ft()} {code} chuyen tien", amount, "MATCHED",
                     f"Khớp đúng tiền: hóa đơn {number} tự chuyển Hoàn tất")
            # no earlier bank match to pay twice: the customer pays this same code again later in the file
            matched = matched or (code, amount)
        elif case == "spaced":
            money_in(f"MBVCB.{random.randint(10**7, 10**8 - 1)}.{code[:4].lower()} {code[4:].lower()}.CT tu tai khoan",
                     amount, "MATCHED", f"Khớp dù mã viết thường, có khoảng trắng và tiền tố ngân hàng: {number} Hoàn tất")
        elif case == "over":
            money_in(f"CT DEN:{ft()} {code} thanh toan don hang", amount * 10, "OVERPAID",
                     f"Gõ thừa một số 0, thừa {vnd(amount * 9)}: {number} Hoàn tất kèm nhãn Chuyển thừa; "
                     f"xử lý: Hoàn tiền khách")
        elif case == "under":
            short = min(20_000, amount // 2)
            money_in(f"{code} thanh toan", amount - short, "UNDERPAID",
                     f"Chuyển thiếu {vnd(short)}: {number} vẫn chờ; xử lý: Thu phần còn lại")
        else:
            short = min(50_000, amount // 2)
            money_in(f"CT DEN:{ft()} chuyen tien mua hang", amount - short, "UNMATCHED",
                     f"Khách xóa mã và chuyển thiếu {vnd(short)}: không gắn được hóa đơn, {number} chờ rồi tự hủy; "
                     f"xử lý: Khớp tay hoặc Hoàn tiền khách")
    if len(pending) < len(cases):
        missing.append(f"chỉ có {len(pending)}/{len(cases)} hóa đơn VietQR đang chờ: thiếu các trường hợp "
                       f"{', '.join(cases[len(pending):])} (chạy lại với --create)")

    for invoice, payment in expired[:1]:
        money_in(f"CT DEN:{ft()} {payment['transfer_code']}", payment["payment_amount"], "UNMATCHED",
                 f"Chuyển sau khi {invoice['invoice_code']} hết hạn và đã hủy: hóa đơn không tự sống lại; "
                 f"xử lý: Hoàn tiền khách")
    if not expired:
        missing.append("không có hóa đơn hết hạn để làm trường hợp chuyển trễ")

    if matched:
        money_in(f"CT DEN:{ft()} {matched[0]} chuyen lan 2", matched[1], "UNMATCHED",
                 "Khách chuyển hai lần cho cùng một mã: lần hai chưa khớp; xử lý: Hoàn tiền khách")
    else:
        missing.append("chưa có khoản nào được ngân hàng khớp để làm trường hợp chuyển hai lần")

    # Money in and out the app already booked on this account (deposits, supplier payments, expenses...)
    for row in ledger_rows:
        kind = LEDGER_LINES.get(row["txn_type"])
        if kind is None:
            continue
        prefix, note = kind
        amount, credit = abs(row["signed_amount"]), row["signed_amount"] > 0
        detail = ascii_upper(row.get("note") or "")
        content = detail if detail.startswith(prefix) else f"{prefix} {detail}".strip()
        lines.append(Line(vn(row["occurred_at"]), content, amount, credit,
                          "UNMATCHED" if credit else "", note, random_party() if credit else ("", "", "")))

    # Bank-only money the app does not know about
    start = min((line.when for line in lines), default=now - timedelta(hours=4))
    first_day = start.replace(hour=8, minute=0, second=0)
    lines += [
        Line(max(start, first_day + timedelta(minutes=15)), "NOP TIEN MAT VAO TAI KHOAN - CHU CUA HANG BO SUNG VON",
             5_000_000, True, "UNMATCHED", "Chủ nộp vốn, không có mã; xử lý: Không phải doanh thu, lý do Vốn chủ"),
        Line(max(start, first_day + timedelta(minutes=5)), "PHI DICH VU SMS BANKING THANG 12", 11_000, False, "",
             "Tiền ra: phí ngân hàng, chỉ lưu"),
        Line(now - timedelta(minutes=40), "TRA LAI TIEN GUI KHONG KY HAN", 1_850, True, "UNMATCHED",
             "Lãi tiền gửi, không có mã; xử lý: Ghi thu khác"),
    ]
    lines.sort(key=lambda line: line.when)
    for line in lines:
        line.ref = random_ref(line.when)
    return lines, missing


# ------------------------------------------------------------------ ghi file theo bố cục VietinBank
def write_statement(path: Path, account: dict, store: dict, lines: list[Line], opening: int) -> None:
    wb = Workbook()
    ws = wb.active
    ws.title = "sheet1"
    first, last = lines[0].when, lines[-1].when
    holder = (account.get("account_holder") or store.get("name") or "").upper()
    bold = Font(bold=True)

    ws["A1"], ws["A2"] = "NGÂN HÀNG TMCP CÔNG THƯƠNG VIỆT NAM", "VIETNAM JOINT STOCK COMMERCIAL BANK FOR INDUSTRY AND TRADE"
    ws["A3"] = "Chi nhánh/Branch: (DỮ LIỆU DEMO POSTAX)"
    for cell, text in (("F6", "SAO KÊ CHI TIẾT GIAO DỊCH (DEMO)"), ("F7", "TRANSACTIONS STATEMENT (DEMO)"),
                       ("F9", f"Từ ngày:  {first:%d-%m-%Y}  Đến ngày:  {last:%d-%m-%Y}"),
                       ("F10", f"From:  {first:%d-%m-%Y}  To:  {last:%d-%m-%Y}")):
        ws[cell] = text
        ws.merge_cells(f"{cell}:G{cell[1:]}")
        ws[cell].alignment = Alignment(horizontal="center")
    ws["F6"].font = ws["A1"].font = bold
    ws["A13"] = f"Kính gửi Quý khách hàng/Dear Valued Customer: {holder}"
    ws["A14"] = "Số ID Khách hàng/ID No.: (dữ liệu demo)"
    ws["A15"] = f"Địa chỉ/Address: {store.get('address') or ''}"
    ws["A17"] = (f"VietinBank xin trân trọng thông báo Sao kê giao dịch Tài khoản {account.get('account_number') or ''} "
                 f"của Quý khách như sau/VietinBank would like to inform the transaction statement as below:")
    ws["A18"] = "Loại tiền tệ/Currency: VND"
    for col, (vi, en) in enumerate(zip(HEADERS_VI, HEADERS_EN), start=1):
        ws.cell(HEADER_ROW, col, vi).font = bold
        ws.cell(HEADER_ROW + 1, col, en).font = bold
    ws.cell(23, 1, "Số dư đầu kỳ/Opening balance")
    ws.merge_cells("A23:E23")
    ws.cell(23, 6, vnd(opening))

    balance, row = opening, 24
    for no, line in enumerate(lines, start=1):
        balance += line.amount if line.credit else -line.amount
        values = [str(no), f"{line.when:%d-%m-%Y %H:%M:%S}", line.content, "" if line.credit else vnd(line.amount),
                  vnd(line.amount) if line.credit else "", vnd(balance), *line.party, line.ref]
        for col, value in enumerate(values, start=1):
            ws.cell(row, col, value)
        row += 1
    ws.cell(row, 1, "Số dư cuối kỳ/Closing balance")
    ws.merge_cells(f"A{row}:E{row}")
    ws.cell(row, 6, vnd(balance))
    ws.cell(row + 1, 1, "Doanh số phát sinh kỳ báo cáo/Total of report period")
    ws.merge_cells(f"A{row + 1}:C{row + 1}")
    ws.cell(row + 1, 4, vnd(sum(line.amount for line in lines if not line.credit)))
    ws.cell(row + 1, 5, vnd(sum(line.amount for line in lines if line.credit)))
    ws.cell(row + 3, 1, "Ghi chú: sao kê này do công cụ PosTax tạo để DEMO, không phải chứng từ của ngân hàng.")
    ws.merge_cells(f"A{row + 3}:J{row + 3}")
    for col, width in enumerate(WIDTHS, start=1):
        ws.column_dimensions[chr(64 + col)].width = width

    guide = wb.create_sheet("Kịch bản demo")  # the importer reads only the first sheet
    guide.append(["STT", "Thời gian", "Tiền vào", "Tiền ra", "Nội dung", "Kết quả mong đợi", "Ý nghĩa / thao tác khi demo"])
    guide.append(["22", "", "", "", "Dòng tiêu đề tiếng Anh", "1 dòng lỗi", "Màn xem trước báo 1 dòng lỗi, giống sao kê thật"])
    for no, line in enumerate(lines, start=1):
        guide.append([no, f"{line.when:%d/%m %H:%M}", vnd(line.amount) if line.credit else "",
                      "" if line.credit else vnd(line.amount), line.content, line.expected or "Chỉ lưu", line.note])
    for col, width in zip("ABCDEFG", (6, 12, 14, 14, 55, 18, 95)):
        guide.column_dimensions[col].width = width
    wb.save(path)


# ------------------------------------------------------------------ kiểm tra bằng bản xem trước của máy chủ
def check_preview(client: httpx.Client, path: Path, account_id: str, lines: list[Line]) -> bool:
    """Server-side dry run (nothing saved); True when every count is what the lines should give."""
    with path.open("rb") as handle:
        summary = ok(client.post(f"{API}/reconciliation/imports", data={
            "import_batch_id": str(new_uuid7()), "account_id": account_id, "dry_run": "true",
            "mapping": json.dumps(MAPPING)}, files={"file": (path.name, handle, "application/octet-stream")}))
    expected = Counter(RESULT_KEYS[line.expected] for line in lines if line.credit)
    checks = [(key, expected.get(key, 0), summary["results"].get(key, 0)) for key in RESULT_KEYS.values()]
    checks += [("dòng tiền ra", sum(not line.credit for line in lines), summary["debit_rows"]),
               ("dòng mới", len(lines), summary["new_rows"]), ("dòng lỗi", 1, summary["invalid_count"])]
    print("\nMáy chủ xem trước (không ghi gì):")
    for name, want, got in checks:
        print(f"  {'OK ' if want == got else 'LỆCH'} {name:<17} mong đợi {want:>2}, máy chủ {got:>2}")
    return all(want == got for _, want, got in checks)


def push(path: Path) -> None:
    adb = shutil.which("adb") or str(Path.home() / "Android/Sdk/platform-tools/adb")
    subprocess.run([adb, "push", str(path), f"/sdcard/Download/{path.name}"], check=True)
    print(f"Đã chép vào điện thoại: Download/{path.name}")


def main() -> None:
    parser = argparse.ArgumentParser(prog="python -m tools.demo_statement", description=__doc__.split("\n\n")[0])
    parser.add_argument("--create", action="store_true", help=f"tạo {CREATED_INVOICES} hóa đơn VietQR demo trước")
    parser.add_argument("--out", type=Path, help="đường dẫn file .xlsx (mặc định: ~/Downloads/saoke_demo_<giờ>.xlsx)")
    parser.add_argument("--push", action="store_true", help="chép file vào thư mục Download của điện thoại (adb)")
    args = parser.parse_args()

    client = postax()
    unverified = pages(client, f"{API}/reconciliation/unverified-payments", {"limit": 200})
    account = qr_account(client, unverified)
    store = ok(client.get(f"{API}/store"))
    created = create_invoices(client, account) if args.create else []
    if created:
        print("Đã tạo hóa đơn demo: " + ", ".join(f"{i['invoice_code']} ({i['status']})" for i in created))

    now = datetime.now(VN_TZ).replace(microsecond=0)
    since = statement_time(client, account["id"]) or now - timedelta(days=3)
    manual = manual_since(client, account["id"], since)[-MAX_MANUAL:]
    pending = [pair for inv in invoices(client, "PENDING_PAYMENT", 50) for pair in transfers(inv, account["id"], "PENDING")]
    expired = [pair for inv in invoices(client, "CANCELLED", 20) for pair in transfers(inv, account["id"], "EXPIRED")]
    rows = [r for r in ledger(client, account["id"], since) if vn(r["occurred_at"]) > since]
    lines, missing = build_lines(pending, manual, expired, already_matched(client, account["id"]), rows, now)
    # Balance at the start of the period: today's book balance minus what the ledger moved since then
    opening = account["current_balance"] - sum(r["signed_amount"] for r in rows)

    out = args.out or (Path.home() / "Downloads" if (Path.home() / "Downloads").is_dir() else Path.cwd()) \
        / f"saoke_demo_{now:%Y%m%d_%H%M}.xlsx"
    write_statement(out, account, store, lines, opening)
    counts = Counter(line.expected or "chỉ lưu (tiền ra)" for line in lines)
    print(f"\nFile: {out}  (tài khoản {account['name']}, {len(lines)} giao dịch, "
          f"{lines[0].when:%d/%m %H:%M} → {lines[-1].when:%d/%m %H:%M})")
    for result, count in counts.most_common():
        print(f"  {count:>3}  {result}")
    for line in lines:
        if line.expected not in ("MANUAL_CONFIRMED", ""):
            print(f"       {line.when:%d/%m %H:%M} {vnd(line.amount):>12}  {line.expected:<16} {line.note}")
    for warning in missing:
        print(f"  Thiếu: {warning}")
    good = check_preview(client, out, account["id"], lines)
    print("\nNhập trên app: dòng tiêu đề 21; cột ngày 2, nội dung 3, ghi nợ 4, ghi có 5, số dư 6, mã giao dịch 10.")
    if args.push:
        push(out)
    if not good:
        fail("kết quả xem trước khác mong đợi (xem các dòng LỆCH ở trên).")


if __name__ == "__main__":
    main()
