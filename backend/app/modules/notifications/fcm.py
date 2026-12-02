"""Máy khách FCM HTTP v1 (không dùng Cloud Functions, không dùng SDK Firebase): backend tự ký JWT bằng khóa của tài
khoản dịch vụ, đổi lấy access token OAuth2 rồi gọi `messages:send`. Chỉ cần `httpx` và `PyJWT` (RS256, cần
`cryptography`, đã có trong requirements).

`FCM_CREDENTIALS_FILE` trỏ tới file JSON tải từ Firebase (Cài đặt dự án, Tài khoản dịch vụ). Không commit file này.
"""
from __future__ import annotations

import json
import logging
import time
from enum import StrEnum
from pathlib import Path
from typing import Optional, Protocol

import httpx
import jwt

from app.core.config import settings

logger = logging.getLogger("postax.fcm")

SCOPE = "https://www.googleapis.com/auth/firebase.messaging"
SEND_URL = "https://fcm.googleapis.com/v1/projects/{project}/messages:send"
CHANNEL_ID = "postax_default"
TIMEOUT_SECONDS = 10.0
TOKEN_SKEW_SECONDS = 120


class FcmResult(StrEnum):
    OK = "OK"
    UNREGISTERED = "UNREGISTERED"  # token no longer valid: delete it
    TRANSIENT = "TRANSIENT"        # retry later (network, 5xx, 429, auth refresh)
    REJECTED = "REJECTED"          # the request itself is wrong: retrying will not help


class FcmClient(Protocol):
    async def send(self, token: str, title: str, body: str, data: dict[str, str]) -> FcmResult: ...


class GoogleFcmClient:
    def __init__(self, credentials_path: str) -> None:
        info = json.loads(Path(credentials_path).read_text(encoding="utf-8"))
        self._project = info["project_id"]
        self._email = info["client_email"]
        self._key = info["private_key"]
        self._token_uri = info.get("token_uri", "https://oauth2.googleapis.com/token")
        self._access_token: Optional[str] = None
        self._expires_at = 0.0
        self._http = httpx.AsyncClient(timeout=TIMEOUT_SECONDS)

    async def _token(self) -> str:
        if self._access_token and time.time() < self._expires_at - TOKEN_SKEW_SECONDS:
            return self._access_token
        now = int(time.time())
        assertion = jwt.encode(
            {"iss": self._email, "scope": SCOPE, "aud": self._token_uri, "iat": now, "exp": now + 3600},
            self._key, algorithm="RS256")
        res = await self._http.post(self._token_uri, data={
            "grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer", "assertion": assertion})
        res.raise_for_status()
        body = res.json()
        self._access_token = body["access_token"]
        self._expires_at = time.time() + int(body.get("expires_in", 3600))
        return self._access_token

    async def send(self, token: str, title: str, body: str, data: dict[str, str]) -> FcmResult:
        message = {"message": {
            "token": token,
            "notification": {"title": title, "body": body},
            "data": {k: str(v) for k, v in data.items()},
            "android": {"priority": "HIGH", "notification": {"channel_id": CHANNEL_ID}},
        }}
        try:
            res = await self._http.post(
                SEND_URL.format(project=self._project), json=message,
                headers={"Authorization": f"Bearer {await self._token()}"})
        except (httpx.HTTPError, KeyError) as exc:
            logger.warning("FCM request failed: %s", type(exc).__name__)
            return FcmResult.TRANSIENT
        return _classify(res)


def _error_code(res: httpx.Response) -> str:
    try:
        error = res.json().get("error", {})
    except ValueError:
        return ""
    for detail in error.get("details", []) or []:
        if detail.get("errorCode"):
            return str(detail["errorCode"])
    return str(error.get("status", ""))


def _classify(res: httpx.Response) -> FcmResult:
    if res.status_code == 200:
        return FcmResult.OK
    code = _error_code(res)
    if res.status_code == 404 or code in {"UNREGISTERED", "NOT_FOUND"}:
        return FcmResult.UNREGISTERED
    if res.status_code in (401, 403) or res.status_code == 429 or res.status_code >= 500:
        return FcmResult.TRANSIENT
    if code == "INVALID_ARGUMENT":
        # A malformed registration token is reported as INVALID_ARGUMENT: drop it.
        return FcmResult.UNREGISTERED
    logger.warning("FCM rejected the message: status=%s code=%s", res.status_code, code)
    return FcmResult.REJECTED


_client: Optional[FcmClient] = None
_resolved = False


def get_fcm_client() -> Optional[FcmClient]:
    """The configured client, or None when FCM is not configured (pushes are then skipped, not queued)."""
    global _client, _resolved
    if not _resolved:
        path = settings.FCM_CREDENTIALS_FILE
        if path and Path(path).is_file():
            try:
                _client = GoogleFcmClient(path)
            except Exception as exc:  # unreadable or incomplete credentials: run without push, never crash the app
                logger.error("FCM credentials unusable (%s): push disabled", type(exc).__name__)
        _resolved = True
    return _client


def set_fcm_client(client: Optional[FcmClient]) -> None:
    """For tests: install a fake client (or None) and skip configuration lookup."""
    global _client, _resolved
    _client, _resolved = client, True


def reset_fcm_client() -> None:
    global _client, _resolved
    _client, _resolved = None, False
