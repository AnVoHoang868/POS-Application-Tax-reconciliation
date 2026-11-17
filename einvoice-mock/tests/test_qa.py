"""QA độc lập cho einvoice-mock (spec 8A.4, 8A.5, 8A.7; ADR 9.6). Kỳ vọng suy từ đặc tả, không từ mã.
Dùng fixture `mock`, `registered` có sẵn (SQLite tạm, đồng hồ và sleep điều khiển được)."""
from __future__ import annotations

import pytest

from tests.conftest import HEADERS, TAX_CODE, sale_body

OTHER_CODE = "0398765432"


def _line(n=1, amount=24000, **extra):
    return {"line_no": n, "name": f"Hàng {n}", "unit": "cái", "quantity": "1.000", "unit_price": amount, "amount": amount,
            **extra}


def _adjust(mock, ref, total, key, code=TAX_CODE, **extra):
    body = {"store_tax_code": code, "pos_invoice_id": "p1", "reason": "Khách trả hàng", "sold_at": "2026-11-17T03:00:00Z",
            "total_amount": total, **extra}
    return mock.post(f"/v1/invoices/{ref}/adjust", body, key)


def _other_store(mock):
    res = mock.post("/v1/registrations", {"store_tax_code": OTHER_CODE, "name": "Hộ B", "address": "2 Lê Lợi"})
    assert res.json()["status"] == "ACCEPTED"


def _body_for(code, **override):
    return sale_body(store_tax_code=code, seller={"name": "Hộ B", "address": "2 Lê Lợi", "tax_code": code}, **override)


# ------------------------------------------------------------------------------------------------ 8A.4 content checks

@pytest.mark.parametrize("field", ["name", "address", "tax_code"])
@pytest.mark.parametrize("blank", ["", "   ", "\t\n"])
def test_qa_8a4_seller_fields_must_not_be_blank(registered, field, blank):
    seller = {"name": "Hộ A", "address": "1 Lê Lợi", "tax_code": TAX_CODE, field: blank}

    res = registered.issue(seller=seller)

    assert res.status_code == 422 and res.json()["code"] == "INVALID_CONTENT" and f"seller.{field}" in res.json()["fields"]


@pytest.mark.parametrize("total, ok", [(23999, False), (24000, True), (24001, False)])
def test_qa_8a4_total_must_equal_the_sum_of_lines_boundary(registered, total, ok):
    res = registered.issue(total_amount=total)

    assert (res.status_code == 201) is ok and (ok or res.json()["code"] == "INVALID_CONTENT")


def test_qa_8a4_many_lines_sum_is_checked(registered):
    lines = [_line(1, 10000), _line(2, 5000), _line(3, 9000)]

    assert registered.issue(lines=lines, total_amount=24000).status_code == 201
    bad = registered.issue(lines=lines, total_amount=23000)
    assert bad.status_code == 422 and "total_amount" in bad.json()["fields"]


@pytest.mark.parametrize("line, field", [
    ({"line_no": 1, "name": "x", "quantity": "1", "amount": 1}, "unit_price"),
    ({"line_no": 1, "name": "x", "quantity": "1", "unit_price": "1", "amount": 1}, "unit_price"),
    ({"line_no": 1, "name": "x", "quantity": "1", "unit_price": True, "amount": 1}, "unit_price"),
    ({"line_no": 1, "name": "x", "quantity": "1", "unit_price": 1.5, "amount": 1}, "unit_price"),
    ({"line_no": 1, "name": "x", "quantity": "1", "unit_price": -1, "amount": 1}, "unit_price"),
    ({"line_no": 1, "name": "   ", "quantity": "1", "unit_price": 1, "amount": 1}, "name"),
    ({"line_no": 1, "name": "x", "quantity": "-1", "unit_price": 1, "amount": 1}, "quantity"),
    ({"line_no": 1, "name": "x", "quantity": "abc", "unit_price": 1, "amount": 1}, "quantity"),
    ({"line_no": 1, "name": "x", "quantity": "NaN", "unit_price": 1, "amount": 1}, "quantity"),
    ({"line_no": 1, "name": "x", "quantity": None, "unit_price": 1, "amount": 1}, "quantity"),
    ({"line_no": 1, "name": "x", "quantity": "1", "unit_price": 1, "amount": -1}, "amount"),
    ({"line_no": 1, "name": "x", "quantity": "1", "unit_price": 1}, "amount"),
])
def test_qa_8a4_line_content_errors(registered, line, field):
    res = registered.issue(lines=[line], total_amount=line.get("amount", 1) if isinstance(line.get("amount"), int) else 1)

    assert res.status_code == 422 and res.json()["code"] == "INVALID_CONTENT"
    assert f"lines[1].{field}" in res.json()["fields"], res.json()


@pytest.mark.parametrize("quantity", ["Infinity", "1e999999999"])
def test_qa_8a4_non_finite_quantity_is_not_valid_content(registered, quantity):
    line = {"line_no": 1, "name": "x", "unit": "cái", "quantity": quantity, "unit_price": 1, "amount": 1}

    res = registered.issue(lines=[line], total_amount=1)

    assert res.status_code == 422 and res.json()["code"] == "INVALID_CONTENT", res.text


def test_qa_8a4_smallest_positive_quantity_and_zero_total_are_accepted(registered):
    line = {"line_no": 1, "name": "Quà tặng", "unit": "cái", "quantity": "0.001", "unit_price": 0, "amount": 0}

    assert registered.issue(lines=[line], total_amount=0).status_code == 201


def test_qa_8a4_buyer_is_optional_and_no_signature_is_required(registered):
    assert registered.issue(buyer=None).status_code == 201
    assert registered.issue(buyer={"name": "Nguyễn Văn A"}).status_code == 201
    body = sale_body()
    assert not any("sign" in k.lower() for k in body)                                     # nothing like a signature is sent
    assert registered.post("/v1/invoices", body, "k-nosign").status_code == 201


@pytest.mark.parametrize("sold_at", [None, "", "2026-13-45T00:00:00Z", "hôm qua", 123, {"a": 1}])
def test_qa_8a4_sale_time_is_mandatory_and_must_be_a_moment(registered, sold_at):
    res = registered.issue(sold_at=sold_at)

    assert res.status_code == 422 and "sold_at" in res.json()["fields"]


def test_qa_8a4_seller_tax_code_must_match_the_store(registered):
    res = registered.issue(seller={"name": "A", "address": "B", "tax_code": OTHER_CODE})

    assert res.status_code == 422 and "seller.tax_code" in res.json()["fields"]


@pytest.mark.parametrize("raw", ["not json", "[]", "null", '"text"', ""])
def test_qa_8a4_malformed_body_is_422_never_500(registered, raw):
    res = registered.client.post("/v1/invoices", content=raw, headers={**HEADERS, "Idempotency-Key": "k-raw",
                                                                       "Content-Type": "application/json"})

    assert res.status_code == 422 and res.json()["code"] == "INVALID_CONTENT"


def test_qa_8a4_absurdly_large_amounts_do_not_crash(registered):
    big = 10 ** 30

    res = registered.issue(lines=[_line(1, big)], total_amount=big)

    assert res.status_code < 500


# ------------------------------------------------------------------------------------------------ registration

@pytest.mark.parametrize("code, accepted", [
    ("0312345678", True), ("0312345678-001", True),
    ("031234567", False), ("03123456789", False), ("0312345678-01", False), ("0312345678-0012", False),
    ("abcdefghij", False), (" 0312345678", False), ("0312345678 ", False), ("0312345678\n", False),
    ("٠٣١٢٣٤٥٦٧٨", False),                                       # Arabic-Indic digits are not a tax code
    ("03123456 78", False), ("", False), ("0312345678-", False),
])
def test_qa_registration_tax_code_format(mock, code, accepted):
    res = mock.post("/v1/registrations", {"store_tax_code": code, "name": "Hộ A", "address": "1 Lê Lợi"})

    if accepted:
        assert res.status_code in (200, 201) and res.json()["status"] == "ACCEPTED"
    else:
        assert res.status_code in (201, 422) and (res.status_code == 422 or res.json()["status"] == "REJECTED"), res.text


@pytest.mark.parametrize("name, address", [("", "1 Lê Lợi"), ("   ", "1 Lê Lợi"), ("Hộ A", ""), ("Hộ A", "  "),
                                           (None, "1 Lê Lợi"), ("Hộ A", None)])
def test_qa_registration_needs_name_and_address(mock, name, address):
    res = mock.post("/v1/registrations", {"store_tax_code": TAX_CODE, "name": name, "address": address})

    assert res.status_code == 201 and res.json()["status"] == "REJECTED" and res.json()["registration_ref"] is None
    assert mock.issue().json()["code"] == "STORE_NOT_REGISTERED"


def test_qa_rejected_registration_can_be_corrected_and_then_accepted(mock):
    bad = mock.post("/v1/registrations", {"store_tax_code": TAX_CODE, "name": "", "address": ""})
    good = mock.post("/v1/registrations", {"store_tax_code": TAX_CODE, "name": "Hộ A", "address": "1 Lê Lợi"})

    assert bad.json()["status"] == "REJECTED" and good.json()["status"] == "ACCEPTED"
    assert good.json()["registration_ref"].startswith("MOCK-") and mock.issue().status_code == 201
    assert mock.get(f"/v1/registrations/{TAX_CODE}").json()["status"] == "ACCEPTED"
    assert mock.get("/v1/registrations/0300000000").status_code == 404


def test_qa_unregistered_store_is_rejected_and_the_answer_is_not_a_5xx(mock):
    for key in ("a", "b"):
        res = mock.post("/v1/invoices", sale_body(), key)
        assert res.status_code == 422 and res.json()["code"] == "STORE_NOT_REGISTERED"
    assert mock.get("/v1/invoices").json()["count"] == 0


# ------------------------------------------------------------------------------------------------ adjustments

@pytest.mark.parametrize("first, second, second_ok", [
    (-24000, -1, False),           # the original is used up
    (-23999, -1, True),            # exactly the remaining value
    (-23999, -2, False),           # one over the remaining value
    (-12000, -12000, True), (-12000, -12001, False)])
def test_qa_8a4_adjustments_boundary_of_remaining_value(registered, first, second, second_ok):
    ref = registered.issue().json()["provider_ref"]
    assert _adjust(registered, ref, first, "a1").status_code == 201

    res = _adjust(registered, ref, second, "a2")

    assert (res.status_code == 201) is second_ok
    if not second_ok:
        assert res.status_code == 422 and res.json()["code"] == "ADJUSTMENT_EXCEEDS_ORIGINAL"
        assert res.json()["remaining_amount"] == 24000 + first


@pytest.mark.parametrize("total", [-24001, -10 ** 12])
def test_qa_8a4_single_adjustment_over_the_original_is_422(registered, total):
    ref = registered.issue().json()["provider_ref"]

    res = _adjust(registered, ref, total, "a1")

    assert res.status_code == 422 and res.json()["code"] == "ADJUSTMENT_EXCEEDS_ORIGINAL"


@pytest.mark.parametrize("total", [0, 1, -0.5, True, "-100", None])
def test_qa_8a4_adjustment_must_be_a_negative_integer(registered, total):
    ref = registered.issue().json()["provider_ref"]

    res = _adjust(registered, ref, total, "a1")

    assert res.status_code == 422 and res.json()["code"] == "INVALID_CONTENT"


def test_qa_8a4_adjustment_needs_an_issued_original_never_an_adjustment_or_replaced_one(registered):
    registered.set_faults(issue_mode="END_OF_DAY")
    held = registered.issue().json()["provider_ref"]
    held_adjust = _adjust(registered, held, -1000, "h1")
    registered.set_faults(issue_mode="INSTANT")
    ref = registered.issue().json()["provider_ref"]
    adjustment = _adjust(registered, ref, -1000, "a1").json()["provider_ref"]
    replaced = registered.issue().json()["provider_ref"]
    assert registered.post(f"/v1/invoices/{replaced}/replace", sale_body(reason="Sai"), "r1").status_code == 201

    assert held_adjust.status_code == 422 and held_adjust.json()["code"] == "ORIGINAL_NOT_ISSUED"
    for target, key in ((adjustment, "x1"), (replaced, "x2")):
        res = _adjust(registered, target, -100, key)
        assert res.status_code == 422 and res.json()["code"] == "ORIGINAL_NOT_ISSUED", target


def test_qa_8a4_adjusting_another_stores_invoice_is_404(registered):
    _other_store(registered)
    ref = registered.issue().json()["provider_ref"]

    res = _adjust(registered, ref, -1000, "a1", code=OTHER_CODE)

    assert res.status_code == 404
    assert registered.get(f"/v1/invoices/{ref}").json()["status"] == "ISSUED"


def test_qa_8a4_adjustment_reference_and_list_view(registered):
    original = registered.issue().json()
    adj = _adjust(registered, original["provider_ref"], -9000, "a1").json()

    full = registered.get(f"/v1/invoices/{adj['provider_ref']}").json()

    assert full["kind"] == "ADJUSTMENT" and full["total_amount"] == -9000 and full["original_ref"] == original["provider_ref"]
    assert original["number"] and str(original["number"]) in full["reference_note"] and original["series"] in full["reference_note"]


# ------------------------------------------------------------------------------------------------ idempotency, numbering

def test_qa_8a4_replay_does_not_consume_a_number_and_returns_the_identical_answer(registered):
    body = sale_body()
    first = registered.post("/v1/invoices", body, "k1")
    replays = [registered.post("/v1/invoices", body, "k1") for _ in range(3)]
    nxt = registered.issue()

    assert first.status_code == 201 and all(r.status_code == 200 and r.json() == first.json() for r in replays)
    assert (first.json()["number"], nxt.json()["number"]) == (1, 2)
    assert registered.get("/v1/invoices").json()["count"] == 2


def test_qa_8a4_same_key_for_another_operation_or_store_is_409(registered):
    _other_store(registered)
    ref = registered.issue(key="shared").json()["provider_ref"]

    other_op = _adjust(registered, ref, -1000, "shared")
    other_store = registered.post("/v1/invoices", _body_for(OTHER_CODE), "shared")

    for res in (other_op, other_store):
        assert res.status_code == 409 and res.json()["code"] == "IDEMPOTENCY_KEY_REUSED"
    assert registered.get("/v1/invoices").json()["count"] == 1


def test_qa_8a4_key_order_and_surrounding_spaces_do_not_change_the_identity_of_a_request(registered):
    body = sale_body()
    reordered = dict(reversed(list(body.items())))
    first = registered.post("/v1/invoices", body, "k-ord")

    again = registered.post("/v1/invoices", reordered, "  k-ord  ")

    assert again.status_code == 200 and again.json() == first.json()


def test_qa_8a4_numbers_increase_per_store_and_series_and_codes_are_unique_mock_strings(registered):
    _other_store(registered)
    own = [registered.issue().json() for _ in range(3)]
    other = registered.post("/v1/invoices", _body_for(OTHER_CODE), "k-b").json()

    assert [d["number"] for d in own] == [1, 2, 3] and other["number"] == 1
    assert len({d["tax_authority_code"] for d in own + [other]}) == 4
    assert all(d["tax_authority_code"].startswith("MOCK-") and d["provider_ref"].startswith("MOCK-") for d in own)
    assert all(d["series"].startswith("MOCK-C26M") for d in own) and own[0]["label"] == "MÔ PHỎNG"


# ------------------------------------------------------------------------------------------------ 8A.5 faults

def test_qa_8a5_latency_with_jitter_stays_within_bounds(registered):
    registered.set_faults(latency_ms=100, latency_jitter_ms=50)

    for _ in range(10):
        registered.issue()

    assert len(registered.sleeps) == 10 and all(0.1 <= s <= 0.15 for s in registered.sleeps)


def test_qa_8a5_error_rate_half_is_statistical_and_failures_store_nothing(registered):
    registered.set_faults(error_rate=0.5)

    results = [registered.issue() for _ in range(200)]

    failed = [r for r in results if r.status_code != 201]
    assert 70 <= len(failed) <= 130
    assert all(r.status_code in (500, 502, 503) and r.json()["code"] == "MOCK_INJECTED_ERROR" for r in failed)
    registered.set_faults()
    assert registered.get("/v1/invoices").json()["count"] == 200 - len(failed)


def test_qa_8a5_error_rate_zero_never_fails(registered):
    registered.set_faults(error_rate=0.0, timeout_rate=0.0, reject_rate=0.0)

    assert all(registered.issue().status_code == 201 for _ in range(50))
    assert registered.sleeps == []


def test_qa_8a5_timeout_rate_holds_the_answer_for_timeout_seconds_but_stores_once(registered):
    registered.set_faults(timeout_rate=1.0, timeout_seconds=12)
    body = sale_body()

    first = registered.post("/v1/invoices", body, "k-to")
    registered.set_faults()
    again = registered.post("/v1/invoices", body, "k-to")

    assert registered.sleeps.count(12) == 1 and again.json()["provider_ref"] == first.json()["provider_ref"]
    assert registered.get("/v1/invoices").json()["count"] == 1 and again.json()["number"] == 1


def test_qa_8a5_reject_rate_gives_422_and_stores_nothing_and_the_answer_is_final_for_that_key(registered):
    body = sale_body()
    registered.set_faults(reject_rate=1.0)
    first = registered.post("/v1/invoices", body, "k-rej")
    registered.set_faults()
    replay = registered.post("/v1/invoices", body, "k-rej")
    fresh = registered.issue()

    assert first.status_code == 422 and replay.status_code == 422 and replay.json() == first.json()
    assert fresh.status_code == 201 and fresh.json()["number"] == 1                      # a rejected call used no number


def test_qa_8a5_a_5xx_answer_is_not_remembered_by_the_idempotency_key(registered):
    body = sale_body()
    registered.set_faults(error_rate=1.0)
    for _ in range(3):
        assert registered.post("/v1/invoices", body, "k-5xx").status_code in (500, 502, 503)
    registered.set_faults()

    ok = registered.post("/v1/invoices", body, "k-5xx")
    again = registered.post("/v1/invoices", body, "k-5xx")

    assert (ok.status_code, again.status_code) == (201, 200) and again.json() == ok.json()
    assert registered.get("/v1/invoices").json()["count"] == 1 and ok.json()["number"] == 1


@pytest.mark.parametrize("now_hour, now_minute, now_second, down", [
    (1, 59, 59, False), (2, 0, 0, True), (3, 59, 59, True), (4, 0, 1, False), (5, 0, 0, False)])
def test_qa_8a5_outage_window_boundaries(registered, now_hour, now_minute, now_second, down):
    registered.set_faults(outage_window={"start": "2026-11-16T02:00:00Z", "end": "2026-11-16T04:00:00Z"})
    registered.now = registered.now.replace(hour=now_hour, minute=now_minute, second=now_second)

    res = registered.issue()

    assert (res.status_code == 503) is down
    if down:
        assert res.json()["code"] == "TAX_SYSTEM_DOWN" and res.json()["expected_recovery_at"] == "2026-11-16T04:00:00Z"
        assert res.json()["scope"]


def test_qa_8a5_tax_system_down_blocks_writes_but_not_reads_or_health(registered):
    ref = registered.issue().json()["provider_ref"]
    registered.set_faults(tax_system_down=True)

    assert registered.issue().status_code == 503
    assert _adjust(registered, ref, -1000, "a-down").status_code == 503
    assert registered.post("/v1/batches/close-day").status_code == 503
    assert registered.client.get("/v1/health").status_code == 200
    assert registered.get("/v1/invoices").status_code == 200
    assert registered.get(f"/v1/invoices/{ref}").status_code == 200
    assert registered.get("/v1/invoices").json()["count"] == 1


def test_qa_8a5_fault_profile_put_replaces_everything_and_rejects_bad_values(registered):
    registered.set_faults(error_rate=0.3, latency_ms=5, issue_mode="END_OF_DAY", force_majeure=True)
    registered.set_faults(latency_ms=7)

    profile = registered.get("/v1/admin/fault-profile").json()
    assert (profile["latency_ms"], profile["error_rate"], profile["issue_mode"], profile["force_majeure"]) == (
        7, 0.0, "INSTANT", False)
    for bad in ({"error_rate": -0.1}, {"timeout_rate": 1.01}, {"reject_rate": "0.5"}, {"error_rate": True},
                {"latency_ms": 1.5}, {"latency_ms": True}, {"timeout_seconds": -1}, {"tax_system_down": "yes"},
                {"force_majeure": 1}, {"issue_mode": "end_of_day"}, {"outage_window": {"start": "x"}},
                {"outage_window": {"start": "2026-11-16T04:00:00Z", "end": "2026-11-16T04:00:00Z"}},
                {"outage_window": "now"}, {"unknown": 1}):
        res = registered.client.put("/v1/admin/fault-profile", json=bad, headers=HEADERS)
        assert res.status_code == 422 and res.json()["code"] == "INVALID_FAULT_PROFILE", bad
    assert registered.get("/v1/admin/fault-profile").json() == profile
    for raw in ("[]", "null", "not json"):
        res = registered.client.put("/v1/admin/fault-profile", content=raw,
                                    headers={**HEADERS, "Content-Type": "application/json"})
        assert res.status_code == 422


def test_qa_8a5_end_of_day_numbers_in_arrival_order_per_close_day_and_store_filter(registered):
    _other_store(registered)
    registered.set_faults(issue_mode="END_OF_DAY")
    a1, a2 = registered.issue().json(), registered.issue().json()
    b1 = registered.post("/v1/invoices", _body_for(OTHER_CODE), "k-b1").json()
    assert {a1["status"], a2["status"], b1["status"]} == {"RECEIVED"}
    assert _adjust(registered, a1["provider_ref"], -1, "early").status_code == 422        # not issued yet

    first = registered.post("/v1/batches/close-day", {"store_tax_code": TAX_CODE}).json()
    assert first["closed"] == 2 and sorted(first["provider_refs"]) == sorted([a1["provider_ref"], a2["provider_ref"]])
    assert registered.get(f"/v1/invoices/{b1['provider_ref']}").json()["status"] == "RECEIVED"
    second = registered.post("/v1/batches/close-day").json()
    third = registered.post("/v1/batches/close-day").json()

    assert second["closed"] == 1 and third["closed"] == 0
    numbers = [registered.get(f"/v1/invoices/{d['provider_ref']}").json()["number"] for d in (a1, a2, b1)]
    assert sorted(numbers[:2]) == [1, 2] and numbers[2] == 1
    assert _adjust(registered, a1["provider_ref"], -1000, "late").status_code == 201      # issued after the batch


def test_qa_8a5_close_day_during_outage_keeps_invoices_received_until_recovery(registered):
    registered.set_faults(issue_mode="END_OF_DAY")
    ref = registered.issue().json()["provider_ref"]
    registered.set_faults(issue_mode="END_OF_DAY", tax_system_down=True)

    assert registered.post("/v1/batches/close-day").status_code == 503
    assert registered.get(f"/v1/invoices/{ref}").json()["status"] == "RECEIVED"
    registered.set_faults(issue_mode="END_OF_DAY")

    assert registered.post("/v1/batches/close-day").json()["closed"] == 1


def test_qa_8a5_force_majeure_keeps_a_given_reason_and_flags_the_rest(registered):
    registered.set_faults(force_majeure=True)
    given = registered.issue(late_reason="Mất điện toàn khu vực").json()["provider_ref"]
    default = registered.issue().json()["provider_ref"]
    registered.set_faults()
    plain = registered.issue().json()["provider_ref"]

    assert registered.get(f"/v1/invoices/{given}").json()["late_reason"] == "Mất điện toàn khu vực"
    assert registered.get(f"/v1/invoices/{default}").json()["late_reason"]
    assert registered.get(f"/v1/invoices/{plain}").json()["late_reason"] is None


ROUTES = [("POST", "/v1/registrations"), ("GET", "/v1/registrations/0312345678"), ("POST", "/v1/invoices"),
          ("GET", "/v1/invoices"), ("GET", "/v1/invoices/MOCK-x"), ("POST", "/v1/invoices/MOCK-x/adjust"),
          ("POST", "/v1/invoices/MOCK-x/replace"), ("POST", "/v1/invoices/MOCK-x/error-notice"),
          ("POST", "/v1/batches/close-day"), ("GET", "/v1/admin/fault-profile"), ("PUT", "/v1/admin/fault-profile")]


@pytest.mark.parametrize("method, path", ROUTES)
@pytest.mark.parametrize("headers", [{}, {"X-Api-Key": ""}, {"X-Api-Key": "test-keyx"}, {"X-Api-Key": "TEST-KEY"}])
def test_qa_every_route_but_health_needs_the_exact_api_key(mock, method, path, headers):
    res = mock.client.request(method, path, headers={**headers, "Idempotency-Key": "k"}, json={})

    assert res.status_code == 401 and res.json()["code"] == "UNAUTHORIZED"


# ------------------------------------------------------------------------------------------------ 8A.7 and listing

def test_qa_8a7_1_five_hundred_then_recovery_gives_exactly_one_invoice(registered):
    body = sale_body()
    registered.set_faults(error_rate=1.0)
    assert [registered.post("/v1/invoices", body, "k-1").status_code in (500, 502, 503) for _ in range(5)] == [True] * 5
    assert registered.get("/v1/invoices").json()["count"] == 0
    registered.set_faults()

    res = [registered.post("/v1/invoices", body, "k-1") for _ in range(3)]

    assert [r.status_code for r in res] == [201, 200, 200] and len({r.json()["provider_ref"] for r in res}) == 1
    assert registered.get("/v1/invoices").json()["count"] == 1


def test_qa_8a7_3_outage_then_recovery_loses_nothing_and_duplicates_nothing(registered):
    bodies = [sale_body() for _ in range(3)]
    registered.set_faults(tax_system_down=True, tax_system_scope="Cục Thuế", expected_recovery_at="2026-11-16T09:00:00Z")
    assert [registered.post("/v1/invoices", b, f"k{i}").status_code for i, b in enumerate(bodies)] == [503] * 3
    registered.set_faults()

    first = [registered.post("/v1/invoices", b, f"k{i}") for i, b in enumerate(bodies)]
    second = [registered.post("/v1/invoices", b, f"k{i}") for i, b in enumerate(bodies)]

    assert [r.status_code for r in first] == [201] * 3 and [r.status_code for r in second] == [200] * 3
    assert [r.json()["number"] for r in first] == [1, 2, 3] and [r.json() for r in second] == [r.json() for r in first]
    listing = registered.get("/v1/invoices").json()
    assert listing["count"] == 3 and sorted(i["pos_invoice_id"] for i in listing["items"]) == sorted(
        b["pos_invoice_id"] for b in bodies)


def test_qa_8a7_5_unregistered_store_is_rejected_for_good_without_any_record(mock):
    results = [mock.post("/v1/invoices", sale_body(), f"k{i}") for i in range(3)]

    assert {r.status_code for r in results} == {422} and {r.json()["code"] for r in results} == {"STORE_NOT_REGISTERED"}
    assert mock.get("/v1/invoices").json()["count"] == 0


def test_qa_listing_for_reconciliation_is_half_open_by_sale_time_and_filters_store_and_status(registered):
    _other_store(registered)
    registered.issue(sold_at="2026-10-01T00:00:00Z")
    on_from = registered.issue(sold_at="2026-11-01T00:00:00Z").json()["provider_ref"]
    inside = registered.issue(sold_at="2026-11-30T23:59:59Z").json()["provider_ref"]
    registered.issue(sold_at="2026-12-01T00:00:00Z")
    registered.post("/v1/invoices", _body_for(OTHER_CODE, sold_at="2026-11-15T00:00:00Z"), "k-other")
    registered.set_faults(issue_mode="END_OF_DAY")
    registered.issue(sold_at="2026-11-10T00:00:00Z")                                      # RECEIVED, not issued

    items = registered.get("/v1/invoices", store_tax_code=TAX_CODE, status="ISSUED,ADJUSTED",
                           **{"from": "2026-11-01T00:00:00Z", "to": "2026-12-01T00:00:00Z"}).json()["items"]

    assert [i["provider_ref"] for i in items] == [on_from, inside]
    assert registered.get("/v1/invoices", **{"from": "khong-phai-ngay"}).status_code == 422
    assert registered.get("/v1/invoices", limit=0).status_code == 422
    assert registered.get("/v1/invoices", status="NOPE").json()["count"] == 0


def test_qa_error_notice_checks_store_state_and_accumulates(registered):
    held_body = None
    ref = registered.issue().json()["provider_ref"]
    notice = lambda key, reason="Sai địa chỉ", code=TAX_CODE: registered.post(
        f"/v1/invoices/{ref}/error-notice", {"store_tax_code": code, "reason": reason}, key)
    _other_store(registered)

    assert notice("n1").status_code == 201 and notice("n2", "Sai tên").status_code == 201
    assert notice("n3", code=OTHER_CODE).status_code == 404
    assert notice("n4", reason="  ").status_code == 422
    assert len(registered.get(f"/v1/invoices/{ref}").json()["notices"]) == 2
    registered.set_faults(issue_mode="END_OF_DAY")
    held = registered.issue().json()["provider_ref"]
    res = registered.post(f"/v1/invoices/{held}/error-notice", {"store_tax_code": TAX_CODE, "reason": "x"}, "n5")
    assert res.status_code == 422 and res.json()["code"] == "ORIGINAL_NOT_ISSUED" and held_body is None


def test_qa_8a5_end_of_day_batch_numbers_invoices_in_arrival_order_even_within_the_same_second(registered):
    """The clock is frozen, so every invoice arrives 'in the same second'; numbers must still follow the arrival order."""
    registered.set_faults(issue_mode="END_OF_DAY")
    arrived = [registered.issue().json()["provider_ref"] for _ in range(10)]

    closed = registered.post("/v1/batches/close-day").json()

    numbers = [registered.get(f"/v1/invoices/{ref}").json()["number"] for ref in arrived]
    assert closed["provider_refs"] == arrived and numbers == list(range(1, 11))
