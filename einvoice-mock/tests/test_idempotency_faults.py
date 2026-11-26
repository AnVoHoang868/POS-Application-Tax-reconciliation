"""Spec 8A.4 idempotency and 8A.5 fault profile, END_OF_DAY batch."""
import pytest

from tests.conftest import TAX_CODE, sale_body


def test_idempotency_key_is_required(registered):
    res = registered.post("/v1/invoices", sale_body())

    assert res.status_code == 400 and res.json()["code"] == "IDEMPOTENCY_KEY_REQUIRED"


def test_same_key_same_body_returns_the_first_result_without_a_second_invoice(registered):
    body = sale_body()
    first = registered.post("/v1/invoices", body, "key-1")
    second = registered.post("/v1/invoices", body, "key-1")

    assert (first.status_code, second.status_code) == (201, 200)
    assert second.json() == first.json()
    assert registered.get("/v1/invoices").json()["count"] == 1


def test_same_key_different_body_is_409(registered):
    registered.post("/v1/invoices", sale_body(), "key-1")

    res = registered.post("/v1/invoices", sale_body(pos_invoice_code="HD999"), "key-1")

    assert res.status_code == 409 and res.json()["code"] == "IDEMPOTENCY_KEY_REUSED"


def test_a_422_answer_is_replayed_too(mock):
    body = sale_body()
    first = mock.post("/v1/invoices", body, "key-1")
    mock.register()  # registered in between; the first answer must still be replayed

    second = mock.post("/v1/invoices", body, "key-1")

    assert first.status_code == second.status_code == 422 and second.json() == first.json()


def test_error_rate_100_percent_is_5xx_and_nothing_is_stored(registered):
    registered.set_faults(error_rate=1.0)

    res = registered.issue()

    assert res.status_code in (500, 502, 503) and res.json()["code"] == "MOCK_INJECTED_ERROR"
    registered.set_faults(error_rate=0.0)
    assert registered.get("/v1/invoices").json()["count"] == 0


def test_timeout_processes_the_invoice_then_replay_does_not_duplicate(registered):
    registered.set_faults(timeout_rate=1.0, timeout_seconds=30)
    body = sale_body()

    first = registered.post("/v1/invoices", body, "key-t")
    registered.set_faults(timeout_rate=0.0)
    second = registered.post("/v1/invoices", body, "key-t")

    assert 30 in registered.sleeps  # the answer was held back
    assert second.status_code == 200 and second.json()["provider_ref"] == first.json()["provider_ref"]
    assert registered.get("/v1/invoices").json()["count"] == 1


def test_reject_rate_100_percent_gives_422_and_is_replayed(registered):
    registered.set_faults(reject_rate=1.0)
    body = sale_body()

    first = registered.post("/v1/invoices", body, "key-r")
    registered.set_faults(reject_rate=0.0)
    second = registered.post("/v1/invoices", body, "key-r")

    assert first.status_code == 422 and first.json()["code"] == "REJECTED_BY_FAULT_PROFILE"
    assert second.status_code == 422 and registered.get("/v1/invoices").json()["count"] == 0


def test_latency_is_applied(registered):
    registered.set_faults(latency_ms=250)

    registered.issue()

    assert 0.25 in registered.sleeps


def test_tax_system_down_is_503_with_scope_then_recovers(registered):
    registered.set_faults(tax_system_down=True, tax_system_scope="Cục Thuế", expected_recovery_at="2026-11-16T05:00:00Z")

    down = registered.issue()
    registered.set_faults(tax_system_down=False)
    up = registered.issue()

    assert down.status_code == 503 and down.json()["code"] == "TAX_SYSTEM_DOWN"
    assert down.json()["scope"] == "Cục Thuế" and down.json()["expected_recovery_at"] == "2026-11-16T05:00:00Z"
    assert up.status_code == 201


def test_outage_window_follows_the_clock(registered):
    registered.set_faults(outage_window={"start": "2026-11-16T02:00:00Z", "end": "2026-11-16T04:00:00Z"})

    inside = registered.issue()
    registered.now = registered.now.replace(hour=4, minute=0, second=1)
    after = registered.issue()

    assert inside.status_code == 503 and after.status_code == 201


def test_end_of_day_holds_received_until_close_day(registered):
    registered.set_faults(issue_mode="END_OF_DAY")
    first, second = registered.issue().json(), registered.issue().json()
    assert first["status"] == second["status"] == "RECEIVED" and first["number"] is None

    closed = registered.post("/v1/batches/close-day", {"store_tax_code": TAX_CODE})

    assert closed.status_code == 200 and closed.json()["closed"] == 2
    numbers = [registered.get(f"/v1/invoices/{r['provider_ref']}").json() for r in (first, second)]
    assert [n["status"] for n in numbers] == ["ISSUED", "ISSUED"] and [n["number"] for n in numbers] == [1, 2]
    assert registered.post("/v1/batches/close-day").json()["closed"] == 0


def test_force_majeure_marks_late_reason(registered):
    registered.set_faults(force_majeure=True)

    ref = registered.issue().json()["provider_ref"]

    assert registered.get(f"/v1/invoices/{ref}").json()["late_reason"].startswith("Bất khả kháng")


def test_fault_profile_roundtrip_and_validation(mock):
    mock.set_faults(error_rate=0.5, latency_ms=10)
    assert mock.get("/v1/admin/fault-profile").json()["error_rate"] == 0.5

    for bad in ({"error_rate": 1.5}, {"issue_mode": "X"}, {"bogus": 1}, {"outage_window": {"start": "b", "end": "a"}},
                {"latency_ms": -1}):
        res = mock.client.put("/v1/admin/fault-profile", json=bad, headers={"X-Api-Key": "test-key"})
        assert res.status_code == 422 and res.json()["code"] == "INVALID_FAULT_PROFILE", bad
    assert mock.get("/v1/admin/fault-profile").json()["error_rate"] == 0.5  # untouched by the refused updates


@pytest.mark.parametrize("path", ["/v1/admin/fault-profile", "/v1/batches/close-day"])
def test_admin_routes_need_the_key(mock, path):
    assert mock.client.post(path).status_code in (401, 405)
