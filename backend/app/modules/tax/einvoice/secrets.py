"""Encrypted provider credentials of a store (ADR-M11-0002 D-0002-03, 2.3; slice S10b).

AES-256-GCM at the application layer. The master key comes from `EINVOICE_SECRET_KEY` (base64, 32 bytes) and carries an
id (`EINVOICE_SECRET_KEY_ID`) that is stored with every record, so the key can be rotated: `EINVOICE_SECRET_KEYS_OLD`
(`id:key,id2:key2`) keeps old keys for DECRYPTION only, and `rotate` / `rotate_all` re-encrypt under the current one.
Every encryption uses a fresh random 12-byte nonce, and the AAD is the store id: a ciphertext copied to another store
does not decrypt. The stored blob is `nonce || ciphertext || tag`.

Rules kept here:
- This is the only module that decrypts and the only one that imports the secret model (a test greps for it).
- A secret never reaches a log, an audit row, an exception message, a `repr` or a response: it lives in `SecretValue`
  (masked `repr`/`str`) and error messages carry no secret and no key material.
- Outside `development` there is no default key (BR-SEC-04): `keyring_from_settings` raises `SecretConfigError`; production
  also refuses the development key, which exists only to let `development` run without setup.
- Replacing the key store by a KMS only needs `encrypt` / `decrypt` to change.
"""
from __future__ import annotations

import base64
import binascii
import os
import re
import uuid
from dataclasses import dataclass, field
from typing import Awaitable, Callable, Mapping, Optional

from cryptography.exceptions import InvalidTag
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.core.config import settings
from app.db.models.einvoice_secret import EinvoiceProviderSecret

KEY_BYTES = 32
NONCE_BYTES = 12
TAG_BYTES = 16
KEY_ID_RE = re.compile(r"[A-Za-z0-9_.-]{1,20}")
PROVIDER_SEPAY = "SEPAY"
# Fixed key for local development only. It is public (it is in the repository), so it protects nothing: every other
# environment must set EINVOICE_SECRET_KEY, and production also rejects this exact value.
DEV_KEY_BYTES = b"postax-dev-only-einvoice-key-v1!"
DEV_KEY_B64 = base64.b64encode(DEV_KEY_BYTES).decode()
assert len(DEV_KEY_BYTES) == KEY_BYTES


class SecretConfigError(RuntimeError):
    """The master key configuration is missing or wrong. The message never contains key material."""


class SecretError(Exception):
    """A record cannot be decrypted (wrong key, wrong store, damaged data). The message never contains a secret."""


class SecretValue:
    """Holds a secret string; `repr`/`str` are masked so it cannot leak through logging or an exception message."""
    __slots__ = ("_value",)

    """bọc một giá trị bí mật"""
    def __init__(self, value: str):
        self._value = value

    """lấy giá trị thật khi cần dùng"""
    def reveal(self) -> str:
        return self._value

    """che giá trị khi in ra"""
    def __repr__(self) -> str:
        return "SecretValue(***)"

    __str__ = __repr__

    """cho biết có giá trị hay không"""
    def __bool__(self) -> bool:
        return bool(self._value)

    """chặn lưu giá trị bí mật ra ngoài bằng pickle"""
    def __reduce__(self):  # no pickling/copying of the plaintext into caches or task queues
        raise TypeError("SecretValue không được serialize")


"""che client id, chỉ hiện 4 ký tự cuối"""
def mask_client_id(client_id: str) -> str:
    """Client id shown to people: only the last 4 characters (ADR 2.3)."""
    return "****" + client_id[-4:] if len(client_id) > 4 else "****"


@dataclass(frozen=True, slots=True)
class SepayCredentials:
    client_id: str
    client_secret: SecretValue

    """che khóa khi in thông tin đăng nhập"""
    def __repr__(self) -> str:
        return f"SepayCredentials(client_id={mask_client_id(self.client_id)!r}, client_secret=***)"


@dataclass(frozen=True, slots=True)
class Keyring:
    current_id: str
    keys: Mapping[str, bytes] = field(repr=False)

    """che khóa khi in bộ khóa"""
    def __repr__(self) -> str:
        return f"Keyring(current_id={self.current_id!r}, ids={sorted(self.keys)})"


@dataclass(frozen=True, slots=True)
class Encrypted:
    blob: bytes = field(repr=False)
    key_id: str


# --- pure crypto ----------------------------------------------------------------------------------------------------

"""giải mã và kiểm tra độ dài khóa chủ"""
def _decode_key(text: str, label: str) -> bytes:
    text = text.strip()
    for decoder in (lambda t: base64.b64decode(t, validate=True), base64.urlsafe_b64decode):
        try:
            raw = decoder(text)
        except (binascii.Error, ValueError):
            continue
        if len(raw) == KEY_BYTES:
            return raw
        break
    raise SecretConfigError(f"{label} phải là base64 của đúng {KEY_BYTES} byte")


"""kiểm tra tên định danh của khóa"""
def _key_id(value: str, label: str) -> str:
    if not KEY_ID_RE.fullmatch(value or ""):
        raise SecretConfigError(f"{label} chỉ gồm chữ, số, _ . - và dài 1..20 ký tự")
    return value


"""tạo bộ khóa từ các giá trị cấu hình"""
def keyring_from_values(
    environment: str, key: Optional[str], key_id: str, old_keys: str = "",
) -> Keyring:
    """Keyring from the three settings. Raises `SecretConfigError` when the key is missing outside `development`, is the
    development key in production, or any entry is malformed."""
    env = (environment or "").lower()
    key = (key or "").strip()
    if not key:
        if env != "development":
            raise SecretConfigError("EINVOICE_SECRET_KEY bắt buộc ngoài môi trường development")
        key = DEV_KEY_B64
    current = _decode_key(key, "EINVOICE_SECRET_KEY")
    if env == "production" and current == DEV_KEY_BYTES:
        raise SecretConfigError("EINVOICE_SECRET_KEY không được dùng khóa phát triển khi ENVIRONMENT=production")
    current_id = _key_id(key_id, "EINVOICE_SECRET_KEY_ID")
    keys = {current_id: current}
    for entry in re.split(r"[,;\s]+", (old_keys or "").strip()):
        if not entry:
            continue
        old_id, sep, old_key = entry.partition(":")
        if not sep:
            raise SecretConfigError("EINVOICE_SECRET_KEYS_OLD phải có dạng id:key,id2:key2")
        old_id = _key_id(old_id, "id trong EINVOICE_SECRET_KEYS_OLD")
        raw = _decode_key(old_key, "khóa trong EINVOICE_SECRET_KEYS_OLD")
        if keys.get(old_id, raw) != raw:
            raise SecretConfigError(f"Khóa '{old_id}' xuất hiện hai lần với giá trị khác nhau")
        keys[old_id] = raw
    return Keyring(current_id, keys)


"""tạo bộ khóa từ cấu hình máy chủ"""
def keyring_from_settings() -> Keyring:
    return keyring_from_values(settings.ENVIRONMENT, settings.EINVOICE_SECRET_KEY, settings.EINVOICE_SECRET_KEY_ID,
                               settings.EINVOICE_SECRET_KEYS_OLD)


"""dữ liệu gắn kèm khi mã hóa: mã cửa hàng"""
def _aad(store_id: uuid.UUID) -> bytes:
    return str(store_id).encode()


"""mã hóa khóa SePay bằng AES-GCM"""
def encrypt(plaintext: str, store_id: uuid.UUID, keyring: Optional[Keyring] = None) -> Encrypted:
    """Encrypt under the current key with a fresh nonce; the store id is the AAD."""
    ring = keyring or keyring_from_settings()
    nonce = os.urandom(NONCE_BYTES)
    sealed = AESGCM(ring.keys[ring.current_id]).encrypt(nonce, plaintext.encode(), _aad(store_id))
    return Encrypted(nonce + sealed, ring.current_id)


"""giải mã khóa SePay, sai khóa hoặc sai cửa hàng thì báo lỗi"""
def decrypt(blob: bytes, key_id: str, store_id: uuid.UUID, keyring: Optional[Keyring] = None) -> str:
    """Plain text of `blob`. `SecretError` for an unknown key id, a different store, a wrong key or damaged data."""
    ring = keyring or keyring_from_settings()
    key = ring.keys.get(key_id)
    if key is None:
        raise SecretError(f"Không có khóa mã hóa '{key_id}' để giải mã")
    data = bytes(blob)
    if len(data) < NONCE_BYTES + TAG_BYTES:
        raise SecretError("Dữ liệu mã hóa quá ngắn")
    try:
        return AESGCM(key).decrypt(data[:NONCE_BYTES], data[NONCE_BYTES:], _aad(store_id)).decode()
    except (InvalidTag, UnicodeDecodeError):
        raise SecretError("Không giải mã được khóa nhà cung cấp (sai khóa chủ, sai cửa hàng hoặc dữ liệu hỏng)") from None


"""mã hóa lại bằng khóa chủ hiện tại"""
def rotate(blob: bytes, key_id: str, store_id: uuid.UUID, keyring: Optional[Keyring] = None) -> Encrypted:
    """Re-encrypt a record under the current key (new nonce)."""
    ring = keyring or keyring_from_settings()
    return encrypt(decrypt(blob, key_id, store_id, ring), store_id, ring)


# --- database side ---------------------------------------------------------------------------------------------------
# The caller owns the transaction; none of these commits.

"""lưu khóa SePay đã mã hóa của cửa hàng"""
async def save_credentials(
    db: AsyncSession, store_id: uuid.UUID, client_id: str, client_secret: str, *,
    updated_by: Optional[uuid.UUID] = None, keyring: Optional[Keyring] = None, provider_code: str = PROVIDER_SEPAY,
) -> None:
    """Insert or replace the store's credentials (the config row of the store must exist)."""
    sealed = encrypt(client_secret, store_id, keyring)
    row = await db.get(EinvoiceProviderSecret, store_id, with_for_update=True)
    if row is None:
        db.add(EinvoiceProviderSecret(
            store_id=store_id, provider_code=provider_code, client_id=client_id, client_secret_enc=sealed.blob,
            key_id=sealed.key_id, updated_by=updated_by))
    else:
        row.provider_code, row.client_id = provider_code, client_id
        row.client_secret_enc, row.key_id, row.updated_by = sealed.blob, sealed.key_id, updated_by
    await db.flush()


"""đọc và giải mã khóa SePay của cửa hàng"""
async def load_credentials(
    db: AsyncSession, store_id: uuid.UUID, keyring: Optional[Keyring] = None,
) -> Optional[SepayCredentials]:
    """Decrypted credentials, None when the store has none. `SecretError` when they cannot be decrypted."""
    row = await db.get(EinvoiceProviderSecret, store_id)
    if row is None:
        return None
    return SepayCredentials(row.client_id, SecretValue(decrypt(row.client_secret_enc, row.key_id, store_id, keyring)))


"""kiểm tra cửa hàng đã lưu khóa chưa"""
async def has_credentials(db: AsyncSession, store_id: uuid.UUID) -> bool:
    return await db.scalar(select(EinvoiceProviderSecret.store_id).where(EinvoiceProviderSecret.store_id == store_id)) is not None


"""lấy client id đã che để hiển thị"""
async def masked_client_id(db: AsyncSession, store_id: uuid.UUID) -> Optional[str]:
    """For views: the client id with only its last 4 characters, None without credentials."""
    client_id = await db.scalar(select(EinvoiceProviderSecret.client_id).where(EinvoiceProviderSecret.store_id == store_id))
    return None if client_id is None else mask_client_id(client_id)


"""xóa khóa SePay của cửa hàng"""
async def delete_credentials(db: AsyncSession, store_id: uuid.UUID) -> bool:
    row = await db.get(EinvoiceProviderSecret, store_id, with_for_update=True)
    if row is None:
        return False
    await db.delete(row)
    await db.flush()
    return True


"""mã hóa lại hàng loạt khi đổi khóa chủ"""
async def rotate_all(db: AsyncSession, keyring: Optional[Keyring] = None, *, limit: int = 500) -> int:
    """Re-encrypt up to `limit` records that are not under the current key id; returns how many changed. Run it again
    until it returns 0. Rows locked by another transaction are skipped. A record that cannot be decrypted aborts with
    `SecretError` (nothing partial is committed by this function)."""
    ring = keyring or keyring_from_settings()
    rows = (await db.scalars(
        select(EinvoiceProviderSecret).where(EinvoiceProviderSecret.key_id != ring.current_id)
        .order_by(EinvoiceProviderSecret.store_id).limit(limit).with_for_update(skip_locked=True))).all()
    for row in rows:
        sealed = rotate(row.client_secret_enc, row.key_id, row.store_id, ring)
        row.client_secret_enc, row.key_id = sealed.blob, sealed.key_id
    await db.flush()
    return len(rows)


CredentialsLoader = Callable[[uuid.UUID], Awaitable[Optional[SepayCredentials]]]


"""tạo hàm nạp khóa cho client SePay"""
def credentials_loader(session_factory: async_sessionmaker[AsyncSession], keyring: Optional[Keyring] = None) -> CredentialsLoader:
    """Loader for the SePay client: one short read-only session per call, closed before any HTTP request starts."""
    async def load(store_id: uuid.UUID) -> Optional[SepayCredentials]:
        async with session_factory() as db:
            return await load_credentials(db, store_id, keyring)
    return load


@dataclass(frozen=True, slots=True)
class KeyAudit:
    """Read-only health of the stored credentials against a keyring (counts only, no store ids, no secrets)."""
    total: int
    not_current: int       # still encrypted under an older key id: `rotate_all` has work to do
    undecryptable: int     # cannot be decrypted with this keyring: the key was lost or is wrong


"""thử giải mã mọi khóa đã lưu và đếm số lỗi"""
async def audit_keys(db: AsyncSession, keyring: Optional[Keyring] = None) -> KeyAudit:
    """Try to decrypt every stored credential and count the problems. Writes nothing; plain text is dropped at once."""
    ring = keyring or keyring_from_settings()
    rows = (await db.execute(select(
        EinvoiceProviderSecret.store_id, EinvoiceProviderSecret.client_secret_enc, EinvoiceProviderSecret.key_id))).all()
    not_current = bad = 0
    for store_id, blob, key_id in rows:
        not_current += key_id != ring.current_id
        try:
            decrypt(blob, key_id, store_id, ring)
        except SecretError:
            bad += 1
    return KeyAudit(len(rows), not_current, bad)
