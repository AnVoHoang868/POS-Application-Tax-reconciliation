"""M10-2: the upload size guard runs before the multipart body is parsed (pure ASGI middleware, no DB)."""
from __future__ import annotations

import json

import pytest

from app.modules.reconciliation.statement.reader import MAX_FILE_BYTES
from app.modules.reconciliation.upload_limit import (
    MAX_REQUEST_BODY_BYTES, MULTIPART_OVERHEAD_BYTES, ImportUploadLimitMiddleware,
)

PATH = "/api/v1/reconciliation/imports"
LIMIT = 100


class Recorder:
    """A downstream app that records whether and how much it read."""

    def __init__(self, read_body: bool = True):
        self.called = False
        self.read = 0
        self.read_body = read_body

    async def __call__(self, scope, receive, send):
        self.called = True
        if self.read_body:
            while True:
                message = await receive()
                self.read += len(message.get("body", b""))
                if not message.get("more_body", False):
                    break
        await send({"type": "http.response.start", "status": 200, "headers": []})
        await send({"type": "http.response.body", "body": b"ok"})


AUTH = (b"authorization", b"Bearer not-validated-here")


def scope(headers: list[tuple[bytes, bytes]], method="POST", path=PATH, auth=True) -> dict:
    return {"type": "http", "method": method, "path": path, "headers": ([AUTH] if auth else []) + headers,
            "state": {}}


def feeder(chunks: list[bytes]):
    queue = list(chunks)

    async def receive():
        body = queue.pop(0) if queue else b""
        return {"type": "http.request", "body": body, "more_body": bool(queue)}
    return receive


async def run(app, sc, receive):
    sent: list[dict] = []

    async def send(message):
        sent.append(message)

    await app(sc, receive, send)
    start = next(m for m in sent if m["type"] == "http.response.start")
    body = b"".join(m.get("body", b"") for m in sent if m["type"] == "http.response.body")
    return start["status"], body


def middleware(inner):
    return ImportUploadLimitMiddleware(inner, PATH, max_body_bytes=LIMIT)


def test_limit_is_the_file_cap_plus_a_multipart_allowance():
    assert MAX_REQUEST_BODY_BYTES == MAX_FILE_BYTES + MULTIPART_OVERHEAD_BYTES
    assert MAX_REQUEST_BODY_BYTES < 6 * 1024 * 1024      # nginx allows 6m for this route


async def test_declared_length_over_the_limit_is_413_and_the_app_never_runs():
    inner = Recorder()
    status, body = await run(middleware(inner), scope([(b"content-length", str(LIMIT + 1).encode())]), feeder([b"x"]))
    payload = json.loads(body)
    assert status == 413 and not inner.called
    assert payload["success"] is False and payload["error"]["code"] == "IMPORT_FILE_TOO_LARGE"
    assert payload["error"]["details"] == {"reason": "FILE_SIZE", "max_bytes": MAX_FILE_BYTES}


async def test_declared_length_at_the_limit_passes():
    inner = Recorder()
    status, _ = await run(middleware(inner), scope([(b"content-length", str(LIMIT).encode())]),
                          feeder([b"x" * LIMIT]))
    assert status == 200 and inner.called and inner.read == LIMIT


@pytest.mark.parametrize("value", [b"abc", b"-1", b"1e3", b"", b"10 20"])
async def test_non_numeric_content_length_is_400(value):
    inner = Recorder()
    status, body = await run(middleware(inner), scope([(b"content-length", value)]), feeder([b""]))
    assert status == 400 and not inner.called
    assert json.loads(body)["error"]["code"] == "VALIDATION_FAILED"


async def test_chunked_body_over_the_limit_is_aborted_with_413():
    inner = Recorder()
    chunks = [b"x" * 60, b"x" * 60, b"x" * 60]      # 180 bytes, no content-length
    status, body = await run(middleware(inner), scope([(b"transfer-encoding", b"chunked")]), feeder(chunks))
    assert status == 413 and json.loads(body)["error"]["code"] == "IMPORT_FILE_TOO_LARGE"
    assert inner.called and inner.read <= LIMIT       # it never got past the budget


async def test_chunked_body_within_the_limit_passes():
    inner = Recorder()
    status, _ = await run(middleware(inner), scope([(b"transfer-encoding", b"chunked")]),
                          feeder([b"x" * 40, b"x" * 40]))
    assert status == 200 and inner.read == 80


async def test_missing_length_without_chunking_is_counted_too():
    inner = Recorder()
    status, _ = await run(middleware(inner), scope([]), feeder([b"x" * 150]))
    assert status == 413 and inner.read == 0   # aborted on the first chunk


async def test_no_body_and_no_length_passes():
    inner = Recorder()
    status, _ = await run(middleware(inner), scope([]), feeder([b""]))
    assert status == 200 and inner.called


async def test_other_paths_and_methods_are_untouched():
    for sc in (scope([(b"content-length", b"999999")], path="/api/v1/products"),
               scope([(b"content-length", b"999999")], method="GET"),
               scope([(b"content-length", b"999999")], method="PUT")):
        inner = Recorder(read_body=False)
        status, _ = await run(middleware(inner), sc, feeder([b""]))
        assert status == 200 and inner.called


async def test_trailing_slash_on_the_path_is_still_guarded():
    inner = Recorder()
    status, _ = await run(middleware(inner), scope([(b"content-length", b"500")], path=PATH + "/"), feeder([b"x"]))
    assert status == 413 and not inner.called


async def test_request_id_from_the_outer_middleware_is_echoed():
    inner = Recorder()
    sc = scope([(b"content-length", b"500")])
    sc["state"]["request_id"] = "rid-123"
    _, body = await run(middleware(inner), sc, feeder([b"x"]))
    assert json.loads(body)["request_id"] == "rid-123"


async def test_non_http_scopes_pass_through():
    called = []

    async def inner(sc, receive, send):
        called.append(sc["type"])

    await ImportUploadLimitMiddleware(inner, PATH, max_body_bytes=LIMIT)({"type": "lifespan"}, None, None)
    assert called == ["lifespan"]


# ------------------------------------------------------------------ through the real app
async def test_oversize_body_is_refused_before_the_endpoint_runs(client, shop, monkeypatch):
    from app.modules.reconciliation import importer

    async def boom(*args, **kwargs):  # pragma: no cover - must not run
        raise AssertionError("the endpoint must not run for an oversize body")

    monkeypatch.setattr(importer.StatementImportService, "preview", boom)
    store, account, _ = shop
    big = b"a" * (MAX_REQUEST_BODY_BYTES + 1024)
    res = await client.post("/api/v1/reconciliation/imports", headers=store["headers"],
                            data={"account_id": account["id"]}, files={"file": ("x.csv", big, "text/csv")})
    assert res.status_code == 413
    assert res.json()["code"] == "IMPORT_FILE_TOO_LARGE" and res.json()["details"]["max_bytes"] == MAX_FILE_BYTES
    assert res.headers.get("x-request-id")        # still inside the envelope middleware


async def test_oversize_body_of_another_route_is_not_limited_by_this_guard(client, shop):
    store, _, _ = shop
    res = await client.post("/api/v1/accounts", headers=store["headers"],
                            content=b"a" * (MAX_REQUEST_BODY_BYTES + 1024))
    assert res.status_code != 413


# ------------------------------------------------------------------ L-1: 401 before the body is read
@pytest.mark.parametrize("value", [None, b"", b"Basic abc", b"Bearer", b"Bearer   ", b"abc"])
async def test_missing_or_non_bearer_authorization_is_401_before_reading_the_body(value):
    inner = Recorder()
    headers = [(b"authorization", value)] if value is not None else []
    sc = scope(headers + [(b"content-length", b"5")], auth=False)
    sc["state"]["request_id"] = "rid-9"
    status, body = await run(middleware(inner), sc, feeder([b"x" * 5]))
    payload = json.loads(body)
    assert status == 401 and not inner.called and inner.read == 0
    assert payload["success"] is False and payload["error"]["code"] == "AUTH_TOKEN_INVALID"
    assert payload["request_id"] == "rid-9"


async def test_any_bearer_value_passes_to_the_real_authentication():
    inner = Recorder()
    status, _ = await run(middleware(inner), scope([(b"content-length", b"3")]), feeder([b"xyz"]))
    assert status == 200 and inner.called


async def test_other_routes_need_no_header_in_this_guard():
    inner = Recorder(read_body=False)
    status, _ = await run(middleware(inner), scope([], path="/api/v1/products", auth=False), feeder([b""]))
    assert status == 200


async def test_real_app_without_authorization_is_401_and_a_bad_token_is_still_the_auth_layer(client, shop):
    store, account, _ = shop
    res = await client.post("/api/v1/reconciliation/imports", data={"account_id": account["id"]},
                            files={"file": ("x.csv", b"a,b", "text/csv")})
    assert res.status_code == 401 and res.json()["code"] == "AUTH_TOKEN_INVALID"
    assert res.json().get("request_id") or res.headers.get("x-request-id")
    bad = await client.post("/api/v1/reconciliation/imports", headers={"Authorization": "Bearer nonsense"},
                            data={"account_id": account["id"]}, files={"file": ("x.csv", b"a,b", "text/csv")})
    assert bad.status_code == 401
