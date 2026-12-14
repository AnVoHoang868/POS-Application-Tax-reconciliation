"""Dev helper: wire a PosTax store to the SePay Test mode (sandbox) and drive an end-to-end webhook test.

Run inside the backend container (backend/ is mounted at /app):

    docker exec -it postax-backend python -m tools.sepay_sandbox setup     # bank account + webhook secret
    docker exec -it postax-backend python -m tools.sepay_sandbox invoice   # pending VietQR invoice to pay
    docker exec -it postax-backend python -m tools.sepay_sandbox status    # what arrived, what matched

Reads from the environment or `.env`: SEPAY_SANDBOX_API_TOKEN (required), SEPAY_SANDBOX_API_BASE,
POSTAX_API (default http://localhost:8000), POSTAX_EMAIL / POSTAX_PASSWORD (default: seeded demo admin).
`setup` stores the webhook secret as SEPAY_SANDBOX_WEBHOOK_SECRET in `.env` (git-ignored) and never prints it,
and never prints full account numbers.
"""
from __future__ import annotations

import argparse
import os
import sys
from pathlib import Path
from typing import Optional

import httpx
from dotenv import dotenv_values

from app.core.ids import new_uuid7

ENV_FILE = Path(__file__).resolve().parents[1] / ".env"
SANDBOX_BASE = "https://userapi-sandbox.sepay.vn/v2"
SEPAY_BANK_CODE = "ICB"  # SePay `bank_code` is the VietQR short code img.vietqr.io accepts (VietinBank = ICB)
SECRET_KEY = "SEPAY_SANDBOX_WEBHOOK_SECRET"
MIN_SIMULATED_AMOUNT = 10_000


def env(name: str, default: Optional[str] = None) -> Optional[str]:
    return os.environ.get(name) or dotenv_values(ENV_FILE).get(name) or default


def masked(number: str) -> str:
    return f"****{number[-4:]}"


def fail(message: str) -> None:
    sys.exit(f"Lỗi: {message}")


def ok(res: httpx.Response, *codes: int) -> dict:
    if res.status_code not in (codes or (200,)):
        fail(f"{res.request.method} {res.request.url.path} -> {res.status_code} {res.text[:300]}")
    return res.json().get("data") if res.content else {}


def postax() -> httpx.Client:
    client = httpx.Client(base_url=env("POSTAX_API", "http://localhost:8000"), timeout=20)
    token = ok(client.post("/api/v1/auth/login", json={
        "email": env("POSTAX_EMAIL", "admin@postax.vn"), "password": env("POSTAX_PASSWORD", "Password123!")}))
    client.headers["Authorization"] = f"Bearer {token['access_token']}"
    return client


def sepay_account() -> dict:
    token = env("SEPAY_SANDBOX_API_TOKEN") or fail("thiếu SEPAY_SANDBOX_API_TOKEN trong .env")
    res = httpx.get(f"{env('SEPAY_SANDBOX_API_BASE', SANDBOX_BASE)}/bank-accounts",
                    headers={"Authorization": f"Bearer {token}"}, timeout=20)
    if res.status_code != 200:
        fail(f"SePay sandbox trả {res.status_code}: {res.text[:200]}")
    accounts = [a for a in res.json()["data"] if a.get("active") in ("1", 1, True)]
    if not accounts:
        fail("Test mode của SePay chưa có tài khoản ngân hàng nào đang hoạt động.")
    return accounts[0]


def postax_bank_account(client: httpx.Client, number: str) -> Optional[dict]:
    accounts = ok(client.get("/api/v1/accounts"))
    return next((a for a in accounts if a["account_type"] == "BANK" and a.get("account_number") == number
                 and a.get("status") != "CLOSED"), None)


def save_secret(secret: str) -> None:
    lines = ENV_FILE.read_text(encoding="utf-8").splitlines() if ENV_FILE.exists() else []
    lines = [line for line in lines if not line.startswith(f"{SECRET_KEY}=")] + [f"{SECRET_KEY}={secret}"]
    ENV_FILE.write_text("\n".join(lines) + "\n", encoding="utf-8")


def setup(args: argparse.Namespace) -> None:
    client = postax()
    sandbox = sepay_account()
    number = sandbox["account_number"]
    account = postax_bank_account(client, number)
    if account is None:
        account = ok(client.post("/api/v1/accounts", json={
            "name": f"{sandbox.get('bank_short_name') or 'Ngân hàng'} SePay sandbox {number[-4:]}",
            "account_type": "BANK", "bank_code": sandbox.get("bank_code") or SEPAY_BANK_CODE,
            "bank_name": sandbox.get("bank_full_name"), "account_number": number,
            "account_holder": sandbox.get("account_holder_name")}), 201)
        print(f"Đã tạo tài khoản BANK {account['name']} ({masked(number)}).")
    else:
        print(f"Dùng tài khoản BANK có sẵn {account['name']} ({masked(number)}).")

    config = ok(client.get("/api/v1/reconciliation/webhooks/sepay"))
    stored = env(SECRET_KEY)
    if config and stored and stored.endswith(config["secret_hint"]) and not args.rotate:
        print("Webhook đã bật, giữ nguyên khóa trong .env.")
    else:
        config = ok(client.post("/api/v1/reconciliation/webhooks/sepay"))
        save_secret(config.pop("secret"))
        print(f"Đã {'đổi' if args.rotate else 'tạo'} khóa webhook, lưu ở {SECRET_KEY} trong backend/.env.")
    print("\nCấu hình webhook trên my.sepay.vn (Test mode > Tích hợp Webhook > Thêm webhook):")
    print(f"  URL           : <URL công khai của backend>{config['url_path']}")
    print("  Loại sự kiện  : Tất cả;  Định dạng: JSON;  Tài khoản: " + masked(number))
    print(f"  Bảo mật       : API Key = giá trị {SECRET_KEY} trong backend/.env (đuôi ...{config['secret_hint']})")


def invoice(args: argparse.Namespace) -> None:
    client = postax()
    account = postax_bank_account(client, sepay_account()["account_number"]) or fail("chạy `setup` trước.")
    products = ok(client.get("/api/v1/products", params={"limit": 100}))["items"]
    sellable = sorted((p for p in products if p.get("product_type") == "GOODS" and not p.get("track_expiry")
                       and p.get("business_status") == "ON_SALE" and float(p.get("stock_quantity") or 0) >= 1
                       and p["selling_price"] >= MIN_SIMULATED_AMOUNT), key=lambda p: p["selling_price"])
    product = sellable[0] if sellable else fail("không có sản phẩm còn hàng để bán thử.")
    amount = product["selling_price"]
    created = ok(client.post("/api/v1/pos/checkout", json={
        "id": str(new_uuid7()), "items": [{"product_id": product["id"], "quantity": "1"}],
        "payments": [{"id": str(new_uuid7()), "method": "VIETQR", "account_id": account["id"], "amount": amount}],
    }), 201)
    payment = next(p for p in created["payments"] if p.get("transfer_code"))
    print(f"Hóa đơn {created['invoice_code']} ({product['name']}) chờ chuyển khoản, hết hạn lúc "
          f"{created.get('pending_expires_at')} (UTC).")
    print("\nTrên SePay: Test mode > Mô phỏng giao dịch")
    print(f"  Tài khoản : {masked(account['account_number'])}   Loại: Tiền vào")
    print(f"  Số tiền   : {payment['payment_amount']}")
    print(f"  Nội dung  : {payment['transfer_code']}")
    print("\nSau đó chạy: python -m tools.sepay_sandbox status")


def status(args: argparse.Namespace) -> None:
    client = postax()
    config = ok(client.get("/api/v1/reconciliation/webhooks/sepay"))
    print(f"Webhook nhận lần cuối: {config.get('last_received_at') if config else 'chưa bật webhook'}")
    lines = ok(client.get("/api/v1/bank-transactions", params={"limit": args.limit}))["items"]
    for line in lines:
        rec = line.get("reconciliation") or {}
        print(f"  {line['transaction_time'][:19]}  {line['data_source']:<16} {line['transaction_type']:<6} "
              f"{line['amount']:>12,}  {rec.get('result', '-'):<16} {rec.get('processing_status', '')}")
    if not lines:
        print("  Chưa có giao dịch ngân hàng nào.")


def main() -> None:
    parser = argparse.ArgumentParser(prog="python -m tools.sepay_sandbox", description=__doc__.split("\n\n")[0])
    sub = parser.add_subparsers(dest="command", required=True)
    setup_cmd = sub.add_parser("setup", help="tài khoản BANK trùng tài khoản sandbox + bật webhook")
    setup_cmd.add_argument("--rotate", action="store_true", help="đổi khóa webhook (phải dán lại vào SePay)")
    sub.add_parser("invoice", help="tạo hóa đơn chờ chuyển khoản để mô phỏng thanh toán")
    status_cmd = sub.add_parser("status", help="giao dịch ngân hàng gần nhất và kết quả đối soát")
    status_cmd.add_argument("--limit", type=int, default=10)
    args = parser.parse_args()
    {"setup": setup, "invoice": invoice, "status": status}[args.command](args)


if __name__ == "__main__":
    main()
