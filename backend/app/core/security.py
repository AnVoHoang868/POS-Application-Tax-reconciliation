from datetime import datetime, timedelta, timezone
from typing import Optional
import hashlib
import hmac
import secrets
import string
import re
import bcrypt
import jwt

from app.core.config import DEV_SEPAY_API_KEY, is_relaxed_environment, settings

# RFC 5322 compliant regex for standard email addresses
EMAIL_REGEX = re.compile(r"^[a-zA-Z0-9_.+-]+@[a-zA-Z0-9-]+\.[a-zA-Z0-9-.]+$")

# Vietnamese mobile phone regex: 10 digits starting with 0, or international formats +84/84
# followed by standard mobile prefixes (3, 5, 7, 8, 9) and 8 digits
VIETNAM_PHONE_REGEX = re.compile(r"^(?:\+84|84|0)[35789]\d{8}$")


def validate_email_format(email: Optional[str]) -> Optional[str]:
    """
    Validate and normalize email address format.
    Returns cleaned lowercased email or None if empty.
    Raises ValueError on invalid format.
    """
    if email is None:
        return None
    val = email.strip()
    if not val:
        return None
    if not EMAIL_REGEX.match(val):
        raise ValueError("Định dạng email không hợp lệ (Ví dụ: admin@pos-tax.vn).")
    return val.lower()


def validate_vietnam_phone(phone: Optional[str]) -> Optional[str]:
    """
    Validate and normalize Vietnamese mobile phone numbers.
    Accepts 10-digit mobile formats starting with 0, +84, or 84, followed by 3, 5, 7, 8, 9.
    Returns cleaned phone string or None if empty.
    Raises ValueError on invalid format.
    """
    if phone is None:
        return None
    val = phone.strip()
    if not val:
        return None
    # Strip spaces and dashes
    cleaned = re.sub(r"[\s\-.]", "", val)
    if not VIETNAM_PHONE_REGEX.match(cleaned):
        raise ValueError(
            "Số điện thoại không hợp lệ (Phải là số di động Việt Nam gồm 10 chữ số, ví dụ: 0981234567 hoặc +84981234567)."
        )
    return cleaned


def hash_password(plain_password: str) -> str:
    """
    Hash a plain text password using bcrypt.
    """
    salt = bcrypt.gensalt()
    return bcrypt.hashpw(plain_password.encode("utf-8"), salt).decode("utf-8")


def verify_password(plain_password: str, hashed_password: str) -> bool:
    """
    Verify a plain password against its bcrypt hashed counterpart.
    """
    try:
        return bcrypt.checkpw(
            plain_password.encode("utf-8"), hashed_password.encode("utf-8")
        )
    except Exception:
        return False


def generate_temporary_password(length: int = 12) -> str:
    """
    Generate a secure random temporary password containing uppercase,
    lowercase, digits, and special characters.
    """
    if length < 8:
        length = 8
    alphabet = string.ascii_letters + string.digits + "!@#$%^&*"
    # Ensure at least one of each category
    password = [
        secrets.choice(string.ascii_uppercase),
        secrets.choice(string.ascii_lowercase),
        secrets.choice(string.digits),
        secrets.choice("!@#$%^&*"),
    ]
    password += [secrets.choice(alphabet) for _ in range(length - 4)]
    secrets.SystemRandom().shuffle(password)
    return "".join(password)


def generate_activation_token() -> str:
    """
    Generate a cryptographically secure URL-safe activation token (32 bytes entropy).
    """
    return secrets.token_urlsafe(32)


def hash_activation_token(token: str) -> str:
    """
    Hash the activation token with SHA-256 before persisting in store.
    """
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


def validate_password_strength(password: str) -> tuple[bool, str]:
    """
    Validate password meets minimum complexity requirements (BR-SEC-03):
    - Minimum 8 characters
    - Contains uppercase and lowercase letters
    - Contains at least one digit
    """
    if len(password) < 8:
        return False, "Mật khẩu phải có ít nhất 8 ký tự."
    if not re.search(r"[A-Z]", password):
        return False, "Mật khẩu phải chứa ít nhất một chữ hoa."
    if not re.search(r"[a-z]", password):
        return False, "Mật khẩu phải chứa ít nhất một chữ thường."
    if not re.search(r"[0-9]", password):
        return False, "Mật khẩu phải chứa ít nhất một chữ số."
    return True, ""


def validate_strong_password(password: str) -> str:
    """
    Validate password strength and return the password if valid, or raise ValueError.
    """
    is_strong, err_msg = validate_password_strength(password)
    if not is_strong:
        raise ValueError(err_msg)
    return password


def create_access_token(data: dict, expires_delta: Optional[timedelta] = None) -> str:
    """
    Create a signed JWT access token.
    """
    to_encode = data.copy()
    now = datetime.now(timezone.utc)
    if expires_delta:
        expire = now + expires_delta
    else:
        expire = now + timedelta(minutes=settings.ACCESS_TOKEN_EXPIRE_MINUTES)

    to_encode.update({"iat": now, "exp": expire})
    return jwt.encode(
        to_encode, settings.JWT_SECRET_KEY, algorithm=settings.JWT_ALGORITHM
    )


def decode_access_token(token: str) -> dict:
    """
    Decode and validate a signed JWT access token.
    Raises jwt.PyJWTError on failure.
    """
    return jwt.decode(
        token, settings.JWT_SECRET_KEY, algorithms=[settings.JWT_ALGORITHM]
    )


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

    expected = settings.SEPAY_WEBHOOK_TOKEN
    if not expected or not token:
        return False  # no configured token means nothing can match (never compare against an empty secret)
    # Constant-time comparison on bytes (compare_digest rejects non-ASCII str).
    return hmac.compare_digest(token.encode("utf-8"), expected.encode("utf-8"))


def sepay_webhook_auth_required() -> bool:
    """BR-SEC-04: outside development/test the webhook always requires the token. In development/test it is checked only
    when a non-default SEPAY_API_KEY is configured (keeps the local flow and the test suite working)."""
    if not is_relaxed_environment(settings.ENVIRONMENT):
        return True
    key = settings.SEPAY_API_KEY
    return bool(key) and key != DEV_SEPAY_API_KEY
