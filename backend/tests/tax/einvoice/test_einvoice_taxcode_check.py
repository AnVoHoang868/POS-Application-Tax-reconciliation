"""ADR-M11-0002 5.5: ownership check of the tax code after the FIRST issued SePay invoice (`taxcode_check.py`).

Pure parts (parser, comparison, masking) need no database. The worker scenarios use real PostgreSQL, the real provider and
`FakeSepay` (its `xml_content` answers `download?type=xml`). Time is injected; nothing sleeps."""
from __future__ import annotations

import logging
import uuid
from datetime import timedelta

import pytest

from app.core.config import settings
from app.modules.tax.einvoice import setup, taxcode_check
from app.modules.tax.einvoice.admin_cli import AdminError, clear_tax_code_mismatch
from app.modules.tax.einvoice.codes import SetupStatus
from tests.helpers import db_execute
from tests.tax.einvoice.einvoice_helpers import einvoice_columns, utcnow
from tests.tax.einvoice.sepay_fake import FakeSepay
from tests.tax.einvoice.test_einvoice_sepay_worker import World, connect, drain, outbox_rows, queue  # noqa: F401
from tests.tax.einvoice.test_einvoice_sepay_worker import world  # noqa: F401  (fixture)

EI = "/api/v1/tax/einvoices"


@pytest.fixture(autouse=True)
def live_endpoint(monkeypatch):
    """The check only runs on the live SePay endpoint (the sandbox always issues as TEST DEMO); tests opt back in."""
    monkeypatch.setattr(settings, "EINVOICE_SEPAY_BASE_URL", "https://einvoice-api.sepay.vn")


def xml(seller_mst: str | None = "0302712571-990", *, provider_mst: str = "0101360697", namespace: str = "") -> bytes:
    """A trimmed invoice XML: the solution provider tax code (MSTTCGP), the seller block (NBan) and a buyer block."""
    seller = f"<MST>{seller_mst}</MST>" if seller_mst is not None else ""
    return (f'<?xml version="1.0" encoding="UTF-8"?><HDon{namespace}><DLHDon><TTChung><MSTTCGP>{provider_mst}</MSTTCGP>'
            f"</TTChung><NDHDon><NBan><Ten>Hộ kinh doanh</Ten>{seller}</NBan><NMua><Ten>Khách lẻ</Ten>"
            f"<MST>9999999999</MST></NMua></NDHDon></DLHDon></HDon>").encode()


# ------------------------------------------------------------------------------------------------------ pure parts

def test_the_parser_reads_the_seller_tax_code_with_its_branch_suffix_and_ignores_the_provider_and_buyer_codes():
    assert taxcode_check.parse_seller_tax_code(xml("0302712571-990")) == "0302712571-990"
    assert taxcode_check.parse_seller_tax_code(xml("0302712571")) == "0302712571"


def test_the_parser_ignores_namespaces_and_surrounding_spaces():
    assert taxcode_check.parse_seller_tax_code(xml(" 0302712571 ", namespace=' xmlns="http://example.test/hd"')) == "0302712571"
    prefixed = b'<a:HDon xmlns:a="urn:x"><a:NBan><a:MST>0302712571</a:MST></a:NBan></a:HDon>'
    assert taxcode_check.parse_seller_tax_code(prefixed) == "0302712571"


@pytest.mark.parametrize("content", [
    b"", b"not xml at all", b"<HDon><NBan></NBan></HDon>", b"<HDon><NBan><MST>  </MST></NBan></HDon>",
    b"<HDon><NMua><MST>0302712571</MST></NMua></HDon>",                                 # no seller block
    b"<HDon><MSTTCGP>0302712571</MSTTCGP></HDon>",                                       # only the provider's code
    b'<!DOCTYPE x [<!ENTITY a "b">]><HDon><NBan><MST>0302712571</MST></NBan></HDon>',   # entity declarations refused
])
def test_the_parser_answers_none_when_the_seller_code_cannot_be_read(content):
    assert taxcode_check.parse_seller_tax_code(content) is None


@pytest.mark.parametrize("registered, found, expected", [
    ("0302712571", "0302712571", True),
    ("0302712571", "0302712571-990", True),            # branch suffix dropped
    ("0302712571-001", "0302712571-990", True),        # on both sides
    ("0302712571", "030 271 2571", True),              # non-digits dropped
    ("0302712571", "0302712572", False),               # clearly different
    ("012345678901", "012345678901", True),            # 12-digit personal number
    ("012345678901", "0123456789", False),
    ("0302712571", None, None), ("0302712571", "", None), ("0302712571", "abc", None), ("0302712571", "12345", None),
    (None, "0302712571", None), ("", "0302712571", None),
])
def test_comparison_is_true_false_or_unknown(registered, found, expected):
    assert taxcode_check.compare_tax_codes(registered, found) is expected


def test_masking_hides_the_last_four_digits_and_never_shows_a_short_code():
    assert taxcode_check.mask_tax_code("0302712571") == "030271****"
    assert taxcode_check.mask_tax_code("1234") == "****" and taxcode_check.mask_tax_code(None) == "****"


# ------------------------------------------------------------------------------------------------- worker scenarios

async def config_row(shop) -> dict:
    row = (await db_execute("SELECT suspended_reason, config_json, registered_tax_code FROM einvoice_provider_configs "
                            "WHERE store_id = :s", s=shop["store_id"]))[0]
    return {"suspended": row[0], "state": (row[1] or {}).get(taxcode_check.CHECK_KEY), "tax_code": row[2]}


def downloads(fake: FakeSepay) -> list[str]:
    return [s.path for s in fake.seen if s.path.endswith("/download")]


async def issue_one(client, shop, session_factory, world, when, *, finish: bool = True):
    """One more sale taken through the worker until SePay confirms it (accepted, then the poll answers Success)."""
    known = set(world.fake.documents)
    await queue(client, shop, session_factory)
    await drain(world, shop, when)
    if finish:
        (reference,) = set(world.fake.documents) - known
        world.fake.succeed(reference)
        return await drain(world, shop, when + timedelta(minutes=5))
    return None


def with_seller(shop, mst: str | None, **kw) -> bytes:
    return xml(mst.replace("{tax_code}", shop["tax_code"]) if mst else mst, **kw)


async def test_a_matching_code_marks_the_store_verified_and_is_never_checked_again(client, shop, session_factory, world, caplog):
    await connect(shop, session_factory, world.fake)
    world.fake.xml_content = with_seller(shop, "{tax_code}-990")
    caplog.set_level(logging.DEBUG)
    now = utcnow() + timedelta(seconds=1)

    await issue_one(client, shop, session_factory, world, now)
    await issue_one(client, shop, session_factory, world, now + timedelta(hours=1))

    state = (await config_row(shop))["state"]
    assert state["status"] == "VERIFIED" and "at" in state
    assert (await config_row(shop))["suspended"] is None
    assert len(downloads(world.fake)) == 1                                   # the second invoice is not downloaded
    assert [e["status"] for e in await einvoice_columns(shop["store_id"])] == ["ISSUED", "ISSUED"]
    assert shop["tax_code"] not in caplog.text and "<NBan>" not in caplog.text


async def test_a_clear_mismatch_suspends_the_store_audits_it_and_keeps_the_issued_invoice(client, shop, session_factory, world, caplog):
    await connect(shop, session_factory, world.fake)
    world.fake.xml_content = xml("0100109106-001")                           # another business
    caplog.set_level(logging.DEBUG)
    now = utcnow() + timedelta(seconds=1)

    await issue_one(client, shop, session_factory, world, now)

    cfg = await config_row(shop)
    assert cfg["suspended"] == "TAX_CODE_MISMATCH" and cfg["state"]["status"] == "MISMATCH"
    assert [e["status"] for e in await einvoice_columns(shop["store_id"])] == ["ISSUED"]      # never cancelled
    (audit,) = await db_execute("SELECT user_id, changes_summary, after_data FROM audit_logs WHERE action_type = "
                                "'EINVOICE_TAX_CODE_MISMATCH' AND store_id = :s", s=shop["store_id"])
    assert audit[0] is None and "010010****" in audit[1] and shop["tax_code"] not in audit[1] and "0100109106" not in audit[1]
    assert "0100109106" not in caplog.text and shop["tax_code"] not in caplog.text and "<NBan>" not in caplog.text
    # the next sale is not sent while the store is suspended
    await issue_one(client, shop, session_factory, world, now + timedelta(hours=1), finish=False)
    assert len(world.fake.documents) == 1
    view = (await client.get(f"{EI}/registration", headers=shop["admin"])).json()
    assert view["setup_status"] == SetupStatus.SUSPENDED and view["suspended_reason"] == "TAX_CODE_MISMATCH"
    assert "mã số thuế" in view["message"] and "không bị hủy" in view["message"]


async def test_a_refresh_with_an_active_account_does_not_lift_the_mismatch(client, shop, session_factory, world):
    await connect(shop, session_factory, world.fake)
    world.fake.xml_content = xml("0100109106")
    now = utcnow() + timedelta(seconds=1)
    await issue_one(client, shop, session_factory, world, now)

    ended = await setup.refresh_accounts_once(session_factory, world.provider, now=now + timedelta(hours=2),
                                              store_id=uuid.UUID(shop["store_id"]))

    assert ended == 0 and (await config_row(shop))["suspended"] == "TAX_CODE_MISMATCH"


async def test_another_account_level_answer_does_not_replace_the_mismatch(session_factory, client, shop, world):
    from app.modules.tax.einvoice import suspension
    await connect(shop, session_factory, world.fake)
    store = uuid.UUID(shop["store_id"])
    await db_execute("UPDATE einvoice_provider_configs SET suspended_reason = 'TAX_CODE_MISMATCH', suspended_at = now() "
                     "WHERE store_id = :s", s=shop["store_id"])

    assert await suspension.suspend_store(session_factory, store, "BILLING_UNPAID", "x", utcnow()) is False
    assert await suspension.resume_store(session_factory, store, utcnow()) is False
    assert (await config_row(shop))["suspended"] == "TAX_CODE_MISMATCH"


@pytest.mark.parametrize("content", [None, b"<HDon><NBan><Ten>x</Ten></NBan></HDon>", b"garbage"])
async def test_an_unreadable_answer_never_suspends_and_is_retried_at_the_next_invoice(client, shop, session_factory, world, content):
    await connect(shop, session_factory, world.fake)
    world.fake.xml_content = content                                         # None: the fake answers no file content
    now = utcnow() + timedelta(seconds=1)

    await issue_one(client, shop, session_factory, world, now)

    cfg = await config_row(shop)
    assert cfg["suspended"] is None and cfg["state"] == {"status": "PENDING", "attempts": 1}
    world.fake.xml_content = with_seller(shop, "{tax_code}")                 # readable this time
    await issue_one(client, shop, session_factory, world, now + timedelta(hours=1))
    assert (await config_row(shop))["state"]["status"] == "VERIFIED" and len(downloads(world.fake)) == 2


async def test_the_check_gives_up_after_five_unreadable_tries_with_a_warning(client, shop, session_factory, world, caplog):
    await connect(shop, session_factory, world.fake)
    world.fake.xml_content = b"garbage"
    caplog.set_level(logging.WARNING)
    now = utcnow() + timedelta(seconds=1)

    for i in range(taxcode_check.MAX_ATTEMPTS + 2):
        await issue_one(client, shop, session_factory, world, now + timedelta(hours=i))

    cfg = await config_row(shop)
    assert cfg["suspended"] is None and cfg["state"] == {"status": "PENDING", "attempts": taxcode_check.MAX_ATTEMPTS}
    assert len(downloads(world.fake)) == taxcode_check.MAX_ATTEMPTS          # no download after the limit
    assert "dừng kiểm tra" in caplog.text and "garbage" not in caplog.text


async def test_a_provider_without_download_skips_the_check(session_factory, shop):
    class Mockish:
        capabilities = object()

    assert await taxcode_check.verify_after_issue(
        session_factory, Mockish(), uuid.UUID(shop["store_id"]), "ref", utcnow()) == "SKIPPED"


async def test_a_failing_download_is_unreadable_not_an_exception(client, shop, session_factory, world):
    await connect(shop, session_factory, world.fake)
    store = uuid.UUID(shop["store_id"])

    class Broken:
        async def download(self, *_args):
            raise RuntimeError("boom")

    result = await taxcode_check.verify_after_issue(session_factory, Broken(), store, "ref", utcnow())

    assert result == "UNREADABLE" and (await config_row(shop))["state"] == {"status": "PENDING", "attempts": 1}
    assert (await config_row(shop))["suspended"] is None


async def test_the_operator_lifts_the_mismatch_and_the_next_invoice_is_checked_again(client, shop, session_factory, world):
    await connect(shop, session_factory, world.fake)
    world.fake.xml_content = xml("0100109106")
    now = utcnow() + timedelta(seconds=1)
    await issue_one(client, shop, session_factory, world, now)
    store = uuid.UUID(shop["store_id"])

    with pytest.raises(AdminError):
        await clear_tax_code_mismatch(session_factory, store_id=store, operator="", reason="đã kiểm tra tài khoản")
    with pytest.raises(AdminError):
        await clear_tax_code_mismatch(session_factory, store_id=store, operator="Admin", reason="ngắn")
    assert await clear_tax_code_mismatch(session_factory, store_id=store, operator="Admin", reason="đã xác nhận đúng MST") is True
    assert await clear_tax_code_mismatch(session_factory, store_id=store, operator="Admin", reason="đã xác nhận đúng MST") is False

    cfg = await config_row(shop)
    assert cfg["suspended"] is None and cfg["state"] is None
    (audit,) = await db_execute("SELECT user_id, changes_summary FROM audit_logs WHERE action_type = "
                                "'EINVOICE_TAX_CODE_MISMATCH_CLEAR' AND store_id = :s", s=shop["store_id"])
    assert audit[0] is None and "Admin" in audit[1]
    world.fake.xml_content = with_seller(shop, "{tax_code}")                  # fixed on the SePay side
    await issue_one(client, shop, session_factory, world, now + timedelta(hours=1))
    assert (await config_row(shop))["state"]["status"] == "VERIFIED"


async def test_the_database_accepts_the_new_reason_and_still_rejects_unknown_ones(shop, session_factory):
    from sqlalchemy.exc import IntegrityError
    await connect_row(shop)
    await db_execute("UPDATE einvoice_provider_configs SET suspended_reason = 'TAX_CODE_MISMATCH', suspended_at = now() "
                     "WHERE store_id = :s", s=shop["store_id"])
    with pytest.raises(IntegrityError):
        await db_execute("UPDATE einvoice_provider_configs SET suspended_reason = 'NOPE', suspended_at = now() "
                         "WHERE store_id = :s", s=shop["store_id"])


async def connect_row(shop) -> None:
    from tests.tax.einvoice.einvoice_helpers import register_sepay
    await register_sepay(shop["store_id"])


async def test_the_sandbox_is_never_checked_because_it_always_issues_as_test_demo(
        client, shop, session_factory, world, monkeypatch):
    monkeypatch.setattr(settings, "EINVOICE_SEPAY_BASE_URL", "")          # empty URL means the sandbox
    await connect(shop, session_factory, world.fake)
    world.fake.xml_content = xml("0302712571-999")                          # not the store's tax code

    await issue_one(client, shop, session_factory, world, utcnow() + timedelta(seconds=1))

    row = await config_row(shop)
    assert row["suspended"] is None and row["state"] is None
    assert len(downloads(world.fake)) == 0
    assert [e["status"] for e in await einvoice_columns(shop["store_id"])] == ["ISSUED"]
