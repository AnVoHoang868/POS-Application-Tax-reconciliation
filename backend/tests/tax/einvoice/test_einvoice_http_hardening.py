"""Security round, item J: the HTTP provider never trusts the shape of an answer or a reference it builds a path from."""
import uuid
from datetime import datetime, timezone

import httpx
import pytest

from app.modules.tax.einvoice.http_provider import HttpEinvoiceProvider, valid_ref
from app.modules.tax.einvoice.provider import (
    ProviderOk, ProviderRejected, ProviderTransient, ProviderUnavailable, RegistrationOk,
)

KEY = uuid.uuid4()
NOW = datetime(2026, 11, 17, tzinfo=timezone.utc)
GOOD = {"provider_ref": "MOCK-abc123", "status": "ISSUED", "series": "C26M", "number": 7,
        "tax_authority_code": "CODE-1", "issued_at": "2026-11-17T01:00:00Z"}


def _provider(handler) -> HttpEinvoiceProvider:
    client = httpx.AsyncClient(transport=httpx.MockTransport(handler), base_url="http://x")
    return HttpEinvoiceProvider("http://x", "k", client=client)


def _json(body, status=200):
    return lambda request: httpx.Response(status, json=body)


@pytest.mark.parametrize("body", [
    {**GOOD, "provider_ref": "../admin"}, {**GOOD, "provider_ref": "a b"}, {**GOOD, "provider_ref": "x" * 101},
    {**GOOD, "provider_ref": 7}, {**GOOD, "provider_ref": ""}, {k: v for k, v in GOOD.items() if k != "provider_ref"},
    {**GOOD, "series": "S" * 21}, {**GOOD, "tax_authority_code": "C" * 101}, {**GOOD, "number": "7"},
    {**GOOD, "number": True}, {**GOOD, "number": 2**31}, {**GOOD, "series": 5}, ["not", "an", "object"], "text", None])
async def test_a_2xx_answer_with_a_bad_shape_is_transient_never_an_exception(body):
    result = await _provider(_json(body)).issue({"x": 1}, KEY)

    assert isinstance(result, ProviderTransient), result


async def test_a_2xx_answer_that_is_not_json_is_transient():
    result = await _provider(lambda request: httpx.Response(200, content=b"<html>oops</html>")).issue({}, KEY)

    assert isinstance(result, ProviderTransient)


async def test_a_good_answer_is_still_read_in_full():
    result = await _provider(_json(GOOD)).issue({}, KEY)

    assert result == ProviderOk("ISSUED", "MOCK-abc123", "C26M", 7, "CODE-1",
                                datetime(2026, 11, 17, 1, 0, tzinfo=timezone.utc))


@pytest.mark.parametrize("ref", ["../x", "a/b", "a?b=1", "a b", "", "x" * 101, "é", "a\n", "MOCK-1;rm"])
async def test_a_reference_that_is_not_a_plain_token_never_reaches_the_url(ref):
    seen = []

    def handler(request):
        seen.append(str(request.url))
        return httpx.Response(200, json=GOOD)

    provider = _provider(handler)
    adjust = await provider.adjust(ref, {}, KEY)
    replace = await provider.replace(ref, {}, KEY)
    notice = await provider.notify_error(ref, {}, KEY)
    status = await provider.status(ref)

    assert seen == []
    assert all(isinstance(r, ProviderRejected) and r.code == "INVALID_PROVIDER_REF" for r in (adjust, replace, notice))
    assert isinstance(status, ProviderTransient)


async def test_a_valid_reference_goes_into_the_path():
    seen = []

    def handler(request):
        seen.append(request.url.path)
        return httpx.Response(200, json=GOOD)

    provider = _provider(handler)
    await provider.adjust("MOCK-abc-1", {}, KEY)
    await provider.status("MOCK-abc-1")

    assert seen == ["/v1/invoices/MOCK-abc-1/adjust", "/v1/invoices/MOCK-abc-1"]
    assert valid_ref("MOCK-" + "a" * 32) and not valid_ref("MOCK_1")


REGISTERED = {"status": "ACCEPTED", "registration_ref": "MOCK-DK-ABC", "registered_at": "2026-11-17T01:00:00Z"}


async def test_registration_reads_the_answer_and_never_invents_a_timestamp():
    ok = await _provider(_json(REGISTERED)).register("0312345678", {})
    no_time = await _provider(_json({**REGISTERED, "registered_at": "not a date"})).register("0312345678", {})
    missing = await _provider(_json({k: v for k, v in REGISTERED.items() if k != "registered_at"})).register("0312345678", {})

    assert ok == RegistrationOk("MOCK-DK-ABC", datetime(2026, 11, 17, 1, 0, tzinfo=timezone.utc))
    assert isinstance(no_time, ProviderTransient) and isinstance(missing, ProviderTransient)


@pytest.mark.parametrize("body", [{"status": "ACCEPTED"}, {**REGISTERED, "registration_ref": "a b"}, [], "x", None])
async def test_a_broken_registration_answer_is_transient(body):
    result = await _provider(_json(body)).register("0312345678", {})

    assert isinstance(result, ProviderTransient)


async def test_a_registration_answer_that_is_not_json_is_transient():
    result = await _provider(lambda r: httpx.Response(201, content=b"nope")).register("0312345678", {})

    assert isinstance(result, ProviderTransient)


@pytest.mark.parametrize("response", [
    httpx.Response(200, content=b"nope"), httpx.Response(200, json={"no_items": 1}), httpx.Response(200, json={"items": 5}),
    httpx.Response(200, json=[1]), httpx.Response(500)])
async def test_a_broken_listing_is_unavailable(response):
    with pytest.raises(ProviderUnavailable):
        await _provider(lambda request: response).list_issued("0312345678", NOW, NOW)


async def test_the_listing_passes_the_limit_to_the_provider():
    seen = []

    def handler(request):
        seen.append(dict(request.url.params))
        return httpx.Response(200, json={"items": []})

    await _provider(handler).list_issued("0312345678", NOW, NOW, 123)

    assert seen[0]["limit"] == "123" and seen[0]["store_tax_code"] == "0312345678"


async def test_401_and_403_stay_transient_so_a_wrong_key_never_kills_the_queue():
    for status in (401, 403):
        result = await _provider(lambda request, s=status: httpx.Response(s, json={"message": "no"})).issue({}, KEY)
        assert isinstance(result, ProviderTransient)


def test_the_engine_hides_bound_parameters_outside_development():
    from app.core.config import settings
    from app.db.session import engine

    assert engine.sync_engine.hide_parameters is (settings.ENVIRONMENT != "development")
