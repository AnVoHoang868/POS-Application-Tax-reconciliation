"""Builds the configured provider (`EINVOICE_PROVIDER`). NONE gives no provider: no worker, registration answers 503.

Fail-fast configuration (ADR-M11-0002 D-0002-01, 3.3, 7.2; BR-SEC-04): `build_provider` raises `RuntimeError` (the
application does not start) when
- the provider is MOCK and `ENVIRONMENT` is not development or test (any other name, including a typo, counts as production);
- the provider is SEPAY and the master key `EINVOICE_SECRET_KEY` is missing (outside `development`), malformed, or the
  development key in production;
- the SePay base URL is not a sandbox URL outside production (test data must never go to production); production may use
  the sandbox (course project) and needs https. An empty URL means the sandbox in every environment.
SePay credentials are read per store from `einvoice_provider_secrets` (never from a global key).
"""
from __future__ import annotations

from typing import Optional
from urllib.parse import urlparse

from app.core.config import is_relaxed_environment, settings
from app.modules.tax.einvoice.http_provider import HttpEinvoiceProvider
from app.modules.tax.einvoice.mock_adapter import MockEinvoiceAdapter
from app.modules.tax.einvoice.provider import EinvoiceProvider
from app.modules.tax.einvoice.secrets import SecretConfigError, credentials_loader, keyring_from_settings

# Development key of the einvoice-mock service. Never accepted in production (BR-SEC-04).
DEV_MOCK_API_KEY = "dev-einvoice-mock-key"
SEPAY_SANDBOX_URL = "https://einvoice-api-sandbox.sepay.vn"
_LOCAL_HOSTS = {"localhost", "127.0.0.1", "::1"}
_cached: Optional[EinvoiceProvider] = None
_built = False


"""kiểm tra và trả về địa chỉ máy chủ SePay"""
def sepay_base_url(environment: str, configured: Optional[str]) -> str:
    """Validated SePay base URL (no trailing slash). Empty means the sandbox."""
    production = environment.lower() == "production"
    url = (configured or "").strip().rstrip("/")
    if not url:
        return SEPAY_SANDBOX_URL
    parts = urlparse(url)
    host = (parts.hostname or "").lower()
    if parts.scheme not in ("https", "http") or not host or parts.path not in ("", "/") or parts.query or parts.username:
        raise RuntimeError("EINVOICE_SEPAY_BASE_URL không hợp lệ (cần dạng https://host)")
    sandbox = "sandbox" in host
    if production:
        # Course project: "production" is only the name of the deployed environment, so the sandbox URL is allowed.
        if parts.scheme != "https":
            raise RuntimeError("EINVOICE_SEPAY_BASE_URL phải dùng https khi ENVIRONMENT=production")
    elif not sandbox and host not in _LOCAL_HOSTS:
        raise RuntimeError("Ngoài production, EINVOICE_SEPAY_BASE_URL phải là sandbox (hoặc localhost cho thử nghiệm)")
    return url


"""cho biết đang dùng SePay thử nghiệm (sandbox) hay thật"""
def sepay_uses_sandbox() -> bool:
    """True when the configured SePay endpoint is the sandbox (an empty URL means the sandbox). Invoices it issues
    are test documents, whatever the environment is called."""
    url = (settings.EINVOICE_SEPAY_BASE_URL or "").strip()
    return not url or "sandbox" in (urlparse(url).hostname or "").lower()


"""tạo nhà cung cấp SePay theo cấu hình"""
def build_sepay_provider() -> EinvoiceProvider:
    from app.db.session import AsyncSessionLocal
    from app.modules.tax.einvoice.sepay.client import SepayClient
    from app.modules.tax.einvoice.sepay.provider import SepayEinvoiceProvider

    base_url = sepay_base_url(settings.ENVIRONMENT, settings.EINVOICE_SEPAY_BASE_URL)
    try:
        keyring = keyring_from_settings()
    except SecretConfigError as exc:
        raise RuntimeError(str(exc)) from None
    if settings.EINVOICE_SEPAY_MAX_RPS < 1:
        raise RuntimeError("EINVOICE_SEPAY_MAX_RPS phải >= 1")
    client = SepayClient(
        base_url, credentials_loader(AsyncSessionLocal, keyring), connect_timeout=settings.EINVOICE_CONNECT_TIMEOUT_SECONDS,
        read_timeout=settings.EINVOICE_SEPAY_READ_TIMEOUT_SECONDS, max_rps=settings.EINVOICE_SEPAY_MAX_RPS)
    return SepayEinvoiceProvider(client)


"""chọn nhà cung cấp theo cấu hình: SePay, mock hoặc không có"""
def build_provider() -> Optional[EinvoiceProvider]:
    kind = settings.EINVOICE_PROVIDER.upper()
    if kind == "NONE":
        return None
    if kind == "SEPAY":
        return build_sepay_provider()
    if kind != "MOCK":
        raise RuntimeError(f"EINVOICE_PROVIDER không hợp lệ: {settings.EINVOICE_PROVIDER}")
    if not is_relaxed_environment(settings.ENVIRONMENT):  # a typo such as "prod" must not let the mock through
        raise RuntimeError("EINVOICE_PROVIDER=MOCK bị cấm khi ENVIRONMENT không phải development hoặc test")
    key = settings.EINVOICE_MOCK_API_KEY or DEV_MOCK_API_KEY
    # The mock client stays frozen; the adapter presents it through the context-based interface (ADR-M11-0002 D-0002-05).
    return MockEinvoiceAdapter(HttpEinvoiceProvider(
        settings.EINVOICE_MOCK_BASE_URL, key, connect_timeout=settings.EINVOICE_CONNECT_TIMEOUT_SECONDS,
        read_timeout=settings.EINVOICE_READ_TIMEOUT_SECONDS))


"""trả về nhà cung cấp dùng chung cho cả tiến trình"""
def get_provider() -> Optional[EinvoiceProvider]:
    """FastAPI dependency (tests override it). One shared client per process."""
    global _cached, _built
    if not _built:
        _cached, _built = build_provider(), True
    return _cached
