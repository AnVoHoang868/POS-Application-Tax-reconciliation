"""BR-SEC-04: no default secret outside development/test (JWT, SePay webhook), constant-time webhook token check."""
import hmac
import inspect
import uuid

import pytest

from app.core import security
from app.core.config import (
    DEV_JWT_SECRET_KEY, DEV_SEPAY_API_KEY, DEV_SEPAY_WEBHOOK_TOKEN, Settings, is_relaxed_environment, load_settings,
    settings,
)

GOOD_JWT = "J" * 48
GOOD = dict(JWT_SECRET_KEY=GOOD_JWT, SEPAY_API_KEY="prod-api-key-123", SEPAY_WEBHOOK_TOKEN="prod-webhook-token-456")


def build(**overrides) -> Settings:
    """Settings that ignore the process environment and .env: only the given values count."""
    values = dict(ENVIRONMENT="production", **GOOD)
    values.update(overrides)
    return load_settings(_env_file=None, **values)


@pytest.mark.parametrize("environment", ["development", "test", "Development"])
def test_relaxed_environments_run_with_defaults(environment):
    cfg = load_settings(_env_file=None, ENVIRONMENT=environment, JWT_SECRET_KEY=DEV_JWT_SECRET_KEY,
                   SEPAY_API_KEY=None, SEPAY_WEBHOOK_TOKEN=None)
    assert is_relaxed_environment(cfg.ENVIRONMENT)


def test_production_accepts_real_secrets():
    assert build().ENVIRONMENT == "production"


@pytest.mark.parametrize("name,value", [
    ("JWT_SECRET_KEY", DEV_JWT_SECRET_KEY),
    ("JWT_SECRET_KEY", ""),
    ("JWT_SECRET_KEY", "short-secret"),
    ("SEPAY_API_KEY", None),
    ("SEPAY_API_KEY", ""),
    ("SEPAY_API_KEY", DEV_SEPAY_API_KEY),
    ("SEPAY_WEBHOOK_TOKEN", None),
    ("SEPAY_WEBHOOK_TOKEN", "   "),
    ("SEPAY_WEBHOOK_TOKEN", DEV_SEPAY_WEBHOOK_TOKEN),
])
def test_production_refuses_missing_or_default_secret(name, value):
    with pytest.raises(RuntimeError) as exc:
        build(**{name: value})
    message = str(exc.value)
    assert name in message and "BR-SEC-04" in message


@pytest.mark.parametrize("environment", ["staging", "production", "PRODUCTION", ""])
def test_every_non_development_environment_is_strict(environment):
    with pytest.raises(RuntimeError):
        build(ENVIRONMENT=environment, JWT_SECRET_KEY=DEV_JWT_SECRET_KEY)


def test_error_message_never_contains_a_secret_value():
    with pytest.raises(RuntimeError) as exc:
        build(SEPAY_WEBHOOK_TOKEN=DEV_SEPAY_WEBHOOK_TOKEN, SEPAY_API_KEY="visible-leak-check-123")
    assert "visible-leak-check-123" not in str(exc.value)
    assert DEV_SEPAY_WEBHOOK_TOKEN not in str(exc.value)


def test_no_default_for_sepay_secrets():
    assert Settings.model_fields["SEPAY_API_KEY"].default is None
    assert Settings.model_fields["SEPAY_WEBHOOK_TOKEN"].default is None


# --- webhook token ---------------------------------------------------------------------------------------------------

def test_verify_uses_constant_time_comparison():
    assert "compare_digest" in inspect.getsource(security.verify_sepay_token)
    assert hmac.compare_digest(b"a", b"a")


def test_verify_sepay_token(monkeypatch):
    monkeypatch.setattr(settings, "SEPAY_WEBHOOK_TOKEN", "right-token")
    assert security.verify_sepay_token("Apikey right-token")
    assert security.verify_sepay_token("right-token")
    assert not security.verify_sepay_token("Apikey wrong-token")
    assert not security.verify_sepay_token("Apikey right-toke")
    assert not security.verify_sepay_token("")
    assert not security.verify_sepay_token(None)
    assert not security.verify_sepay_token("Apikey tókén-không-ascii")  # no TypeError from compare_digest


def test_verify_never_matches_when_no_token_is_configured(monkeypatch):
    monkeypatch.setattr(settings, "SEPAY_WEBHOOK_TOKEN", None)
    assert not security.verify_sepay_token("Apikey ")
    assert not security.verify_sepay_token("Apikey None")
    monkeypatch.setattr(settings, "SEPAY_WEBHOOK_TOKEN", "")
    assert not security.verify_sepay_token("Apikey x")


@pytest.mark.parametrize("environment,api_key,required", [
    ("development", None, False),
    ("development", DEV_SEPAY_API_KEY, False),
    ("development", "real-key", True),
    ("production", DEV_SEPAY_API_KEY, True),
    ("production", None, True),
    ("staging", "real-key", True),
])
def test_webhook_auth_required(monkeypatch, environment, api_key, required):
    monkeypatch.setattr(settings, "ENVIRONMENT", environment)
    monkeypatch.setattr(settings, "SEPAY_API_KEY", api_key)
    assert security.sepay_webhook_auth_required() is required


async def test_webhook_in_production_demands_the_token(client, monkeypatch):
    monkeypatch.setattr(settings, "ENVIRONMENT", "production")
    monkeypatch.setattr(settings, "SEPAY_API_KEY", "prod-api-key-123")
    monkeypatch.setattr(settings, "SEPAY_WEBHOOK_TOKEN", "prod-webhook-token-456")
    payload = {"id": int(uuid.uuid4().int % 10_000_000), "content": "khong khop don nao", "transferAmount": 1000,
               "referenceCode": f"FT_{uuid.uuid4().hex[:12]}"}
    assert (await client.post("/api/v1/webhooks/sepay", json=payload)).status_code == 401
    wrong = await client.post("/api/v1/webhooks/sepay", json=payload, headers={"Authorization": "Apikey nope"})
    assert wrong.status_code == 401
    ok = await client.post("/api/v1/webhooks/sepay", json=payload,
                           headers={"Authorization": "Apikey prod-webhook-token-456"})
    assert ok.status_code == 200
