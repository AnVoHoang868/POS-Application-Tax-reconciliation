import urllib.parse
from app.core.config import settings
from app.db.models.order import Order


def build_transfer_qr_url(
    bank_code: str,
    account_number: str,
    account_name: str,
    amount: int,
    transfer_content: str,
    template: str = "compact2",
) -> str:
    """
    Dynamic VietQR Quicklink conforming to NAPAS standard.
    URL Format: https://img.vietqr.io/image/<BANK_CODE>-<ACCOUNT_NO>-<TEMPLATE>.png?amount=<AMOUNT>&addInfo=<INFO>&accountName=<NAME>
    """
    encoded_info = urllib.parse.quote(transfer_content)
    encoded_name = urllib.parse.quote(account_name)

    return (
        f"https://img.vietqr.io/image/{bank_code}-{account_number}-{template}.png"
        f"?amount={amount}&addInfo={encoded_info}&accountName={encoded_name}"
    )


def generate_vietqr_url(
    bank_code: str,
    account_number: str,
    account_name: str,
    amount: int,
    order_code: str,
    template: str = "compact2",
) -> str:
    """QR của đơn hàng cũ (module orders): nội dung chuyển khoản theo mã đơn."""
    return build_transfer_qr_url(
        bank_code, account_number, account_name, amount, f"Thanh toan don {order_code}", template
    )


def generate_vietqr_for_order(order: Order) -> dict:
    url = generate_vietqr_url(
        bank_code=settings.VIETQR_BANK_CODE,
        account_number=settings.VIETQR_ACCOUNT_NUMBER,
        account_name=settings.VIETQR_ACCOUNT_NAME,
        amount=order.net_payable,
        order_code=order.order_code,
        template=settings.VIETQR_TEMPLATE,
    )
    return {
        "order_id": order.id,
        "order_code": order.order_code,
        "amount": order.net_payable,
        "bank_code": settings.VIETQR_BANK_CODE,
        "account_number": settings.VIETQR_ACCOUNT_NUMBER,
        "account_name": settings.VIETQR_ACCOUNT_NAME,
        "transfer_content": f"Thanh toan don {order.order_code}",
        "qr_url": url,
    }
