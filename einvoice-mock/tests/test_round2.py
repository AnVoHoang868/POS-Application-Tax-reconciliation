"""Review round 2: 64-bit amounts, 12-digit MST, body and fault-profile limits, start-up refusal of the dev key,
non-root image."""
from pathlib import Path

import pytest

from app.config import DEV_API_KEY, MAX_BODY_BYTES, load_settings
from tests.conftest import HEADERS


def _line(amount: int) -> dict:
    return {"line_no": 1, "name": "x", "unit": "cái", "quantity": "1.000", "unit_price": amount, "amount": amount}


@pytest.mark.parametrize("amount", [2 ** 63, 10 ** 30, -(2 ** 63) - 1])
def test_an_amount_beyond_64_bits_is_invalid_content_never_a_500(registered, amount):
    res = registered.issue(lines=[_line(amount)], total_amount=amount)

    assert res.status_code == 422 and res.json()["code"] == "INVALID_CONTENT", res.text


def test_the_largest_64_bit_amount_is_still_accepted(registered):
    biggest = 2 ** 63 - 1

    res = registered.issue(lines=[_line(biggest)], total_amount=biggest)

    assert res.status_code == 201, res.text


@pytest.mark.parametrize("quantity", ["Infinity", "-Infinity", "NaN", "1e999999999", "1e16", "0", "-1"])
def test_quantity_must_be_finite_and_positive(registered, quantity):
    line = {**_line(1), "quantity": quantity}

    res = registered.issue(lines=[line], total_amount=1)

    assert res.status_code == 422 and res.json()["code"] == "INVALID_CONTENT", res.text


@pytest.mark.parametrize("code, accepted", [("031234567890", True), ("0312345678901", False), ("03123456789", False)])
def test_registration_accepts_a_12_digit_personal_id_and_nothing_between(mock, code, accepted):
    res = mock.post("/v1/registrations", {"store_tax_code": code, "name": "Hộ A", "address": "1 Lê Lợi"})

    assert (res.json()["status"] == "ACCEPTED") is accepted


def test_a_body_over_the_limit_is_refused_with_413(registered):
    res = registered.client.post("/v1/invoices", content=b"{" + b" " * (MAX_BODY_BYTES + 10) + b"}",
                                 headers={**HEADERS, "Idempotency-Key": "k-big", "Content-Type": "application/json"})

    assert res.status_code == 413 and res.json()["code"] == "PAYLOAD_TOO_LARGE"
    assert registered.get("/v1/invoices").json()["count"] == 0


def test_a_normal_body_is_not_refused(registered):
    assert registered.issue().status_code == 201


@pytest.mark.parametrize("profile, ok", [
    ({"latency_ms": 60_000}, True), ({"latency_ms": 60_001}, False), ({"latency_jitter_ms": 60_001}, False),
    ({"timeout_seconds": 120}, True), ({"timeout_seconds": 121}, False)])
def test_fault_profile_delays_are_capped(registered, profile, ok):
    res = registered.client.put("/v1/admin/fault-profile", json=profile, headers=HEADERS)

    assert (res.status_code == 200) is ok, res.text


def test_a_nan_timeout_is_refused(registered):
    res = registered.client.put("/v1/admin/fault-profile", content='{"timeout_seconds": NaN}',
                                headers={**HEADERS, "Content-Type": "application/json"})

    assert res.status_code == 422 and res.json()["code"] == "INVALID_FAULT_PROFILE"


def test_start_up_refuses_the_dev_key_unless_explicitly_allowed(monkeypatch):
    monkeypatch.delenv("MOCK_API_KEY", raising=False)
    monkeypatch.delenv("MOCK_ALLOW_DEV_KEY", raising=False)
    with pytest.raises(RuntimeError, match="MOCK_API_KEY"):
        load_settings()
    monkeypatch.setenv("MOCK_API_KEY", DEV_API_KEY)
    with pytest.raises(RuntimeError):
        load_settings()
    monkeypatch.setenv("MOCK_ALLOW_DEV_KEY", "1")
    assert load_settings().api_key == DEV_API_KEY
    monkeypatch.setenv("MOCK_ALLOW_DEV_KEY", "0")
    monkeypatch.setenv("MOCK_API_KEY", "a-private-key")
    assert load_settings().api_key == "a-private-key"


def test_the_image_runs_as_an_unprivileged_user():
    dockerfile = (Path(__file__).resolve().parents[1] / "Dockerfile").read_text(encoding="utf-8")
    lines = [line.strip() for line in dockerfile.splitlines()]

    assert "USER mock" in lines and lines.index("USER mock") < lines.index('CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]')


def test_close_day_numbers_follow_arrival_order_when_refs_sort_the_other_way(registered):
    registered.set_faults(issue_mode="END_OF_DAY")
    arrived = [registered.issue().json()["provider_ref"] for _ in range(25)]

    closed = registered.post("/v1/batches/close-day").json()

    assert closed["provider_refs"] == arrived
    assert [registered.get(f"/v1/invoices/{ref}").json()["number"] for ref in arrived] == list(range(1, 26))


def test_a_nan_timeout_is_refused(registered):
    res = registered.client.put("/v1/admin/fault-profile", content='{"timeout_seconds": NaN}',
                                headers={**HEADERS, "Content-Type": "application/json"})

    assert res.status_code == 422 and res.json()["code"] == "INVALID_FAULT_PROFILE"
