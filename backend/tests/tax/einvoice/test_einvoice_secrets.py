"""S10b: encrypted provider credentials (ADR-M11-0002 D-0002-03, 2.3) and fail-fast configuration (factory)."""
from __future__ import annotations

import base64
import logging
import pickle
import re
import uuid
from pathlib import Path

import pytest
from sqlalchemy import text
from sqlalchemy.exc import IntegrityError

from app.core.config import settings
from app.db.models.einvoice import EinvoiceProviderConfig
from app.db.models.store import Store
from app.modules.tax.einvoice import factory, secrets
from app.modules.tax.einvoice.secrets import (
    DEV_KEY_B64, Keyring, SecretConfigError, SecretError, SecretValue, SepayCredentials, keyring_from_values,
)

APP_DIR = Path(__file__).resolve().parents[3] / "app"
PLAIN = "plain-client-secret-0001"          # dummy, never a real key


def key_b64(seed: int = 1) -> str:
    return base64.b64encode(bytes([seed]) * 32).decode()


def ring(current: str = "k1", seed: int = 1, **old: int) -> Keyring:
    keys = {current: bytes([seed]) * 32}
    keys.update({key_id: bytes([value]) * 32 for key_id, value in old.items()})
    return Keyring(current, keys)


# --- encrypt / decrypt -------------------------------------------------------------------------------------------------

def test_roundtrip_and_blob_layout():
    store = uuid.uuid4()

    sealed = secrets.encrypt(PLAIN, store, ring())

    assert secrets.decrypt(sealed.blob, sealed.key_id, store, ring()) == PLAIN
    assert sealed.key_id == "k1" and len(sealed.blob) == 12 + len(PLAIN) + 16     # nonce + ciphertext + tag
    assert PLAIN.encode() not in sealed.blob


def test_every_encryption_uses_a_fresh_nonce():
    store = uuid.uuid4()

    blobs = [secrets.encrypt(PLAIN, store, ring()).blob for _ in range(50)]

    assert len(set(blobs)) == 50 and len({b[:12] for b in blobs}) == 50


def test_decrypting_for_another_store_fails_because_the_store_id_is_the_aad():
    sealed = secrets.encrypt(PLAIN, uuid.uuid4(), ring())

    with pytest.raises(SecretError):
        secrets.decrypt(sealed.blob, sealed.key_id, uuid.uuid4(), ring())


def test_wrong_key_tampered_short_and_unknown_key_id_fail_without_leaking():
    store = uuid.uuid4()
    sealed = secrets.encrypt(PLAIN, store, ring())
    flipped = bytearray(sealed.blob)
    flipped[15] ^= 1

    for blob, key_id, keys in ((sealed.blob, "k1", ring(seed=2)), (bytes(flipped), "k1", ring()),
                               (sealed.blob[:20], "k1", ring()), (sealed.blob, "missing", ring())):
        with pytest.raises(SecretError) as error:
            secrets.decrypt(blob, key_id, store, keys)
        text_ = str(error.value) + repr(error.value)
        assert PLAIN not in text_ and key_b64() not in text_ and error.value.__cause__ is None
        assert error.value.__suppress_context__ is True or error.value.__context__ is None


def test_rotate_re_encrypts_under_the_current_key_and_old_keys_decrypt_only():
    store = uuid.uuid4()
    old = secrets.encrypt(PLAIN, store, ring("k1", 1))
    both = ring("k2", 2, k1=1)                       # current k2, k1 kept for decryption

    assert secrets.decrypt(old.blob, "k1", store, both) == PLAIN        # old key still decrypts
    rotated = secrets.rotate(old.blob, "k1", store, both)

    assert rotated.key_id == "k2" and rotated.blob != old.blob
    only_new = ring("k2", 2)
    assert secrets.decrypt(rotated.blob, "k2", store, only_new) == PLAIN   # k1 no longer needed
    with pytest.raises(SecretError):
        secrets.decrypt(old.blob, "k1", store, only_new)
    assert secrets.encrypt(PLAIN, store, both).key_id == "k2"             # new records use the current key


# --- key configuration ---------------------------------------------------------------------------------------------------

def test_development_may_use_the_built_in_key_every_other_environment_needs_one():
    assert keyring_from_values("development", None, "k1").current_id == "k1"
    for env in ("staging", "production", "test", ""):
        with pytest.raises(SecretConfigError, match="bắt buộc"):
            keyring_from_values(env, None, "k1")
        with pytest.raises(SecretConfigError):
            keyring_from_values(env, "   ", "k1")


def test_production_rejects_the_development_key_but_staging_may_not_default_to_it():
    with pytest.raises(SecretConfigError, match="khóa phát triển"):
        keyring_from_values("production", DEV_KEY_B64, "k1")
    assert keyring_from_values("production", key_b64(), "k1").current_id == "k1"
    assert keyring_from_values("PRODUCTION", key_b64(), "k1").current_id == "k1"
    with pytest.raises(SecretConfigError):
        keyring_from_values("production", None, "k1")


@pytest.mark.parametrize("bad", ["not base64 !!", base64.b64encode(b"short").decode(), base64.b64encode(b"x" * 33).decode()])
def test_malformed_keys_are_refused_without_echoing_them(bad):
    with pytest.raises(SecretConfigError) as error:
        keyring_from_values("production", bad, "k1")
    assert bad not in str(error.value)


def test_urlsafe_base64_keys_and_key_id_rules():
    urlsafe = base64.urlsafe_b64encode(b"\xfb" * 32).decode()                    # contains - or _ characters
    assert keyring_from_values("production", urlsafe, "k1").keys["k1"] == b"\xfb" * 32
    for bad_id in ("", "x" * 21, "bad id", "a:b"):
        with pytest.raises(SecretConfigError):
            keyring_from_values("production", key_b64(), bad_id)


def test_old_keys_list_is_parsed_and_validated():
    loaded = keyring_from_values("production", key_b64(2), "k2", f"k1:{key_b64(1)}, k0:{key_b64(3)}")

    assert set(loaded.keys) == {"k2", "k1", "k0"} and loaded.keys["k1"] == b"\x01" * 32
    assert keyring_from_values("production", key_b64(2), "k2", "").keys.keys() == {"k2"}
    with pytest.raises(SecretConfigError):
        keyring_from_values("production", key_b64(2), "k2", "k1-no-colon")
    with pytest.raises(SecretConfigError):
        keyring_from_values("production", key_b64(2), "k2", "k1:!!!")
    with pytest.raises(SecretConfigError):
        keyring_from_values("production", key_b64(2), "k2", f"k2:{key_b64(9)}")        # same id, different key
    assert keyring_from_values("production", key_b64(2), "k2", f"k2:{key_b64(2)}").current_id == "k2"


# --- nothing leaks ---------------------------------------------------------------------------------------------------

def test_secret_value_is_masked_everywhere_and_cannot_be_pickled():
    value = SecretValue(PLAIN)
    credentials = SepayCredentials("client-id-ABCD", value)

    shown = [repr(value), str(value), f"{value}", "%s %r" % (value, value), repr(credentials), str(credentials),
             repr({"secret": value}), repr(ring()), repr(secrets.encrypt(PLAIN, uuid.uuid4(), ring()))]

    for line in shown:
        assert PLAIN not in line and key_b64() not in line
    assert value.reveal() == PLAIN and "client-id-ABCD" not in repr(credentials) and "ABCD" in repr(credentials)
    with pytest.raises(TypeError):
        pickle.dumps(value)


def test_crypto_operations_write_nothing_to_the_log(caplog):
    caplog.set_level(logging.DEBUG)
    store = uuid.uuid4()

    sealed = secrets.encrypt(PLAIN, store, ring())
    secrets.decrypt(sealed.blob, "k1", store, ring())
    secrets.rotate(sealed.blob, "k1", store, ring("k2", 2, k1=1))
    with pytest.raises(SecretError):
        secrets.decrypt(sealed.blob, "k1", uuid.uuid4(), ring())

    assert PLAIN not in caplog.text and key_b64() not in caplog.text


def test_only_secrets_py_touches_the_secret_table_and_nothing_stores_a_default_secret():
    allowed = {Path("modules/tax/einvoice/secrets.py"), Path("db/models/einvoice_secret.py"), Path("db/models/__init__.py")}
    pattern = re.compile(r"EinvoiceProviderSecret|einvoice_secret|client_secret_enc")
    offenders = [path.relative_to(APP_DIR) for path in APP_DIR.rglob("*.py")
                 if path.relative_to(APP_DIR) not in allowed and pattern.search(path.read_text(encoding="utf-8"))]

    assert offenders == []
    assert settings.EINVOICE_SECRET_KEY is None or settings.EINVOICE_SECRET_KEY != DEV_KEY_B64   # no default in settings


# --- database ------------------------------------------------------------------------------------------------------------

async def _store_with_config(session_factory) -> uuid.UUID:
    async with session_factory() as db:
        store = Store(name="Cửa hàng khóa", tax_code=f"03{uuid.uuid4().int % 10**8:08d}")
        db.add(store)
        await db.flush()
        db.add(EinvoiceProviderConfig(store_id=store.id, provider_code="SEPAY"))
        await db.commit()
        return store.id


async def test_credentials_roundtrip_in_the_database_and_the_row_holds_no_plaintext(session_factory):
    store = await _store_with_config(session_factory)
    async with session_factory() as db:
        await secrets.save_credentials(db, store, "client-id-ABCD", PLAIN, keyring=ring())
        await db.commit()

    async with session_factory() as db:
        loaded = await secrets.load_credentials(db, store, ring())
        raw = (await db.execute(text("SELECT client_id, client_secret_enc, key_id FROM einvoice_provider_secrets "
                                     "WHERE store_id = :s"), {"s": store})).one()
        assert loaded.client_id == "client-id-ABCD" and loaded.client_secret.reveal() == PLAIN
        assert PLAIN.encode() not in bytes(raw[1]) and raw[2] == "k1"
        assert await secrets.has_credentials(db, store) and await secrets.masked_client_id(db, store) == "****ABCD"


async def test_saving_again_replaces_the_credentials_and_delete_removes_them(session_factory):
    store = await _store_with_config(session_factory)
    async with session_factory() as db:
        await secrets.save_credentials(db, store, "id-one-1111", "secret-one", keyring=ring())
        await secrets.save_credentials(db, store, "id-two-2222", "secret-two", keyring=ring())
        await db.commit()
    async with session_factory() as db:
        loaded = await secrets.load_credentials(db, store, ring())
        count = await db.scalar(text("SELECT count(*) FROM einvoice_provider_secrets WHERE store_id = :s"), {"s": store})
        assert (loaded.client_id, loaded.client_secret.reveal(), count) == ("id-two-2222", "secret-two", 1)
        assert await secrets.delete_credentials(db, store) is True
        assert await secrets.delete_credentials(db, store) is False
        await db.commit()
    async with session_factory() as db:
        assert await secrets.load_credentials(db, store, ring()) is None
        assert not await secrets.has_credentials(db, store) and await secrets.masked_client_id(db, store) is None


async def test_a_ciphertext_copied_to_another_store_does_not_decrypt(session_factory):
    first, second = await _store_with_config(session_factory), await _store_with_config(session_factory)
    async with session_factory() as db:
        await secrets.save_credentials(db, first, "id-first-1111", PLAIN, keyring=ring())
        await secrets.save_credentials(db, second, "id-second-222", "other", keyring=ring())
        blob = await db.scalar(text("SELECT client_secret_enc FROM einvoice_provider_secrets WHERE store_id = :s"), {"s": first})
        await db.execute(text("UPDATE einvoice_provider_secrets SET client_secret_enc = :b WHERE store_id = :s"),
                         {"b": blob, "s": second})
        await db.commit()

    async with session_factory() as db:
        with pytest.raises(SecretError):
            await secrets.load_credentials(db, second, ring())


async def test_rotate_all_moves_every_record_to_the_current_key_and_is_idempotent(session_factory):
    async with session_factory() as db:                                     # other tests leave rows under other key ids
        await db.execute(text("DELETE FROM einvoice_provider_secrets"))
        await db.commit()
    stores = [await _store_with_config(session_factory) for _ in range(3)]
    async with session_factory() as db:
        for number, store in enumerate(stores):
            await secrets.save_credentials(db, store, f"id-{number}-xxxx", f"secret-{number}", keyring=ring("k1", 1))
        await db.commit()
    both = ring("k2", 2, k1=1)

    async with session_factory() as db:
        changed = await secrets.rotate_all(db, both, limit=2)                 # batches
        await db.commit()
    async with session_factory() as db:
        changed += await secrets.rotate_all(db, both, limit=2)
        again = await secrets.rotate_all(db, both)
        await db.commit()
    async with session_factory() as db:
        ids = {s: await db.scalar(text("SELECT key_id FROM einvoice_provider_secrets WHERE store_id = :s"), {"s": s})
               for s in stores}
        loaded = [(await secrets.load_credentials(db, s, ring("k2", 2))).client_secret.reveal() for s in stores]

    assert (changed, again) == (3, 0) and set(ids.values()) == {"k2"}
    assert loaded == ["secret-0", "secret-1", "secret-2"]                    # readable with the new key alone


async def test_secret_table_constraints(session_factory):
    store = await _store_with_config(session_factory)
    orphan = uuid.uuid4()
    insert = ("INSERT INTO einvoice_provider_secrets (store_id, provider_code, client_id, client_secret_enc, key_id) "
              "VALUES (:s, :p, 'id', :b, 'k1')")
    for params, constraint in (({"s": store, "p": "OTHER", "b": b"x" * 40}, "ck_einvoice_provider_secrets_provider"),
                               ({"s": store, "p": "SEPAY", "b": b"x" * 27}, "ck_einvoice_provider_secrets_enc_length"),
                               ({"s": orphan, "p": "SEPAY", "b": b"x" * 40}, "foreign key")):
        async with session_factory() as db:
            with pytest.raises(IntegrityError) as error:
                await db.execute(text(insert), params)
            assert constraint in str(error.value.orig)


async def test_a_loader_reads_with_its_own_short_session(session_factory):
    store = await _store_with_config(session_factory)
    async with session_factory() as db:
        await secrets.save_credentials(db, store, "id-load-3333", PLAIN, keyring=ring())
        await db.commit()
    load = secrets.credentials_loader(session_factory, ring())

    loaded = await load(store)

    assert loaded.client_secret.reveal() == PLAIN and await load(uuid.uuid4()) is None


# --- factory: fail-fast configuration (D-0002-01, 3.3, 7.2) -------------------------------------------------------------

def configure(monkeypatch, **values):
    base = dict(EINVOICE_PROVIDER="SEPAY", ENVIRONMENT="production", EINVOICE_SEPAY_BASE_URL="https://einvoice-api.sepay.vn",
                EINVOICE_SECRET_KEY=key_b64(), EINVOICE_SECRET_KEY_ID="k1", EINVOICE_SECRET_KEYS_OLD="",
                EINVOICE_SEPAY_MAX_RPS=5)
    for name, value in {**base, **values}.items():
        monkeypatch.setattr(settings, name, value)


async def test_production_refuses_the_mock(monkeypatch):
    configure(monkeypatch, EINVOICE_PROVIDER="MOCK", EINVOICE_MOCK_API_KEY="a-real-looking-key")

    with pytest.raises(RuntimeError, match="MOCK bị cấm"):
        factory.build_provider()


async def test_sepay_without_a_key_outside_development_does_not_start(monkeypatch):
    for env in ("production", "staging"):
        configure(monkeypatch, ENVIRONMENT=env, EINVOICE_SECRET_KEY=None,
                  EINVOICE_SEPAY_BASE_URL="https://einvoice-api.sepay.vn" if env == "production"
                  else "https://einvoice-api-sandbox.sepay.vn")
        with pytest.raises(RuntimeError, match="EINVOICE_SECRET_KEY"):
            factory.build_provider()


async def test_production_refuses_the_development_key_and_a_broken_key(monkeypatch):
    configure(monkeypatch, EINVOICE_SECRET_KEY=DEV_KEY_B64)
    with pytest.raises(RuntimeError, match="khóa phát triển"):
        factory.build_provider()
    configure(monkeypatch, EINVOICE_SECRET_KEY="short")
    with pytest.raises(RuntimeError, match="32 byte"):
        factory.build_provider()


@pytest.mark.parametrize("environment, url, message", [
    ("production", "http://einvoice-api.sepay.vn", "https"),
    ("production", "https://einvoice-api.sepay.vn/v1", "không hợp lệ"),
    ("production", "ftp://einvoice-api.sepay.vn", "không hợp lệ"),
    ("development", "https://einvoice-api.sepay.vn", "phải là sandbox"),
    ("staging", "https://evil.example", "phải là sandbox"),
])
async def test_the_sepay_base_url_must_match_the_environment(monkeypatch, environment, url, message):
    configure(monkeypatch, ENVIRONMENT=environment, EINVOICE_SEPAY_BASE_URL=url,
              EINVOICE_SECRET_KEY=key_b64())

    with pytest.raises(RuntimeError, match=message):
        factory.build_provider()


async def test_production_may_use_the_sandbox_url_or_leave_it_empty(monkeypatch):
    """Course project: the deployed environment is called production but talks to the SePay sandbox."""
    for url in (None, "https://einvoice-api-sandbox.sepay.vn"):
        configure(monkeypatch, EINVOICE_SEPAY_BASE_URL=url, EINVOICE_SECRET_KEY=key_b64())
        provider = factory.build_provider()
        assert provider._client.base_url == factory.SEPAY_SANDBOX_URL
        await provider.aclose()


async def test_sepay_builds_with_valid_production_and_development_settings(monkeypatch):
    configure(monkeypatch)
    prod = factory.build_provider()
    assert prod.capabilities.async_issue and prod._client.base_url == "https://einvoice-api.sepay.vn"
    await prod.aclose()

    configure(monkeypatch, ENVIRONMENT="development", EINVOICE_SEPAY_BASE_URL=None, EINVOICE_SECRET_KEY=None)
    dev = factory.build_provider()                                         # built-in key, sandbox URL
    assert dev._client.base_url == factory.SEPAY_SANDBOX_URL
    await dev.aclose()

    configure(monkeypatch, ENVIRONMENT="development", EINVOICE_SEPAY_BASE_URL="http://localhost:9000/")
    local = factory.build_provider()
    assert local._client.base_url == "http://localhost:9000"
    await local.aclose()


async def test_sepay_rate_must_be_positive_and_none_builds_nothing(monkeypatch):
    configure(monkeypatch, EINVOICE_SEPAY_MAX_RPS=0)
    with pytest.raises(RuntimeError, match="MAX_RPS"):
        factory.build_provider()
    configure(monkeypatch, EINVOICE_PROVIDER="NONE")
    assert factory.build_provider() is None
    configure(monkeypatch, EINVOICE_PROVIDER="OTHER")
    with pytest.raises(RuntimeError, match="không hợp lệ"):
        factory.build_provider()


def test_no_default_key_or_credentials_are_committed_to_settings_or_examples():
    root = APP_DIR.parents[1]
    for name in (".env.example", "backend/.env.example", "docker-compose.yml", "docker-compose.prod.yml"):
        path = root / name
        if path.exists():
            content = path.read_text(encoding="utf-8")
            assert DEV_KEY_B64 not in content, name
            assert not re.search(r"EINVOICE_SECRET_KEY\s*[:=]\s*[A-Za-z0-9+/=]{40,}", content), name
