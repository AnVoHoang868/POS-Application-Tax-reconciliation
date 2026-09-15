from typing import Optional
from app.core.config import settings


def verify_sepay_token(authorization_header: Optional[str]) -> bool:
    """
    Validate incoming SePay Webhook authorization header.
    Format usually: 'Apikey <token>'
    """
    if not authorization_header:
        return False

    parts = authorization_header.strip().split(" ")
    if len(parts) == 2 and parts[0].lower() == "apikey":
        token = parts[1]
    else:
        token = parts[0]

    return token == settings.SEPAY_WEBHOOK_TOKEN
