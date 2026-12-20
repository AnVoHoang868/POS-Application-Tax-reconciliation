"""In-process API client (spec 2.2): real FastAPI app through httpx ASGITransport, envelope unwrapped.

Any non-2xx response stops the generator: no retries, no skipping. Tokens never reach logs or errors.
"""
from __future__ import annotations

import json
from typing import Any, Optional

import httpx

API = "/api/v1"


class ApiError(RuntimeError):
    def __init__(self, method: str, path: str, status: int, body: Any, event: str = ""):
        self.status = status
        self.body = body
        err = (body or {}).get("error") if isinstance(body, dict) else None
        code = (err or {}).get("code") if isinstance(err, dict) else None
        msg = body.get("message") if isinstance(body, dict) else body
        details = (err or {}).get("details") if isinstance(err, dict) else None
        super().__init__(f"[{event}] {method} {path} -> {status} {code}: {msg} {json.dumps(details, default=str)}")


class ApiClient:
    def __init__(self, app) -> None:
        self._http = httpx.AsyncClient(transport=httpx.ASGITransport(app=app), base_url="http://seedgen")
        self.tokens: dict[str, str] = {}  # user key -> access token
        self.calls = 0
        self.event = ""

    async def close(self) -> None:
        await self._http.aclose()

    async def request(self, method: str, path: str, *, as_user: Optional[str] = None,
                      json_body: Any = None, params: Optional[dict] = None,
                      expect: tuple[int, ...] = (200, 201), data: Optional[dict] = None,
                      files: Optional[dict] = None) -> Any:
        headers = {}
        if as_user is not None:
            headers["Authorization"] = f"Bearer {self.tokens[as_user]}"
        res = await self._http.request(method, API + path, json=json_body, params=params, headers=headers,
                                       data=data, files=files)
        self.calls += 1
        try:
            body = res.json()
        except ValueError:
            body = res.text
        if res.status_code not in expect:
            raise ApiError(method, path, res.status_code, body, self.event)
        if isinstance(body, dict) and "success" in body and "request_id" in body:
            return body.get("data")
        return body

    async def get(self, path: str, as_user: str, params: Optional[dict] = None) -> Any:
        return await self.request("GET", path, as_user=as_user, params=params)

    async def post(self, path: str, body: Any = None, as_user: Optional[str] = None,
                   expect: tuple[int, ...] = (200, 201)) -> Any:
        return await self.request("POST", path, as_user=as_user, json_body=body, expect=expect)

    async def patch(self, path: str, body: Any, as_user: str) -> Any:
        return await self.request("PATCH", path, as_user=as_user, json_body=body)

    async def put(self, path: str, body: Any, as_user: str) -> Any:
        return await self.request("PUT", path, as_user=as_user, json_body=body)

    async def login(self, user_key: str, email: str, password: str) -> dict:
        data = await self.post("/auth/login", {"email": email, "password": password})
        self.tokens[user_key] = data["access_token"]
        return data
