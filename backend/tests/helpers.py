"""Shared test helpers for the M1 flows."""
from __future__ import annotations

import random
import uuid

STRONG = "Password123!"


def vn_phone() -> str:
    return f"09{random.randint(10000000, 99999999)}"


async def register_store(client, label: str = "owner", password: str = STRONG) -> dict:
    sfx = uuid.uuid4().hex[:8]
    email = f"{label}_{sfx}@test.com"
    res = await client.post("/api/v1/auth/register-store", json={
        "store_name": f"Store {sfx}", "admin_name": f"Admin {sfx}", "email": email,
        "password": password, "phone": vn_phone(),
    })
    assert res.status_code == 201, res.text
    data = res.json()
    return {
        "email": email, "password": password, "token": data["access_token"],
        "headers": {"Authorization": f"Bearer {data['access_token']}"},
        "user": data["user"], "store_id": data["user"]["store_id"], "store": data["store"],
    }


async def login(client, email: str, password: str):
    return await client.post("/api/v1/auth/login", json={"email": email, "password": password})


async def create_staff(client, admin_headers: dict, role: str = "STAFF", label: str = "staff",
                       password: str = "Temp12345", **extra) -> dict:
    sfx = uuid.uuid4().hex[:8]
    email = f"{label}_{sfx}@test.com"
    body = {"full_name": f"{label} {sfx}", "email": email, "username": f"{label}_{sfx}",
            "role": role, "password": password, **extra}
    res = await client.post("/api/v1/users", json=body, headers=admin_headers)
    assert res.status_code == 201, res.text
    return {"email": email, "password": password, "user": res.json(), "id": res.json()["id"]}


async def ready_staff(client, admin_headers: dict, role: str = "STAFF", label: str = "staff",
                      final_password: str = "Final12345", **extra) -> dict:
    """Create a staff member, log in, complete the forced password change, return usable headers."""
    s = await create_staff(client, admin_headers, role, label, **extra)
    res = await login(client, s["email"], s["password"])
    assert res.status_code == 200, res.text
    assert res.json()["must_change_password"] is True
    h = {"Authorization": f"Bearer {res.json()['access_token']}"}
    ch = await client.post("/api/v1/auth/change-password", headers=h, json={
        "current_password": s["password"], "new_password": final_password})
    assert ch.status_code == 200, ch.text
    s["password"] = final_password
    s["headers"] = {"Authorization": f"Bearer {ch.json()['access_token']}"}
    return s


async def db_execute(sql: str, **params):
    """Run raw SQL against the test database (to set up states the API cannot reach)."""
    from sqlalchemy import text
    from sqlalchemy.ext.asyncio import create_async_engine
    from sqlalchemy.pool import NullPool
    from app.core.config import settings
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    async with engine.begin() as conn:
        res = await conn.execute(text(sql), params)
        rows = res.fetchall() if res.returns_rows else None
    await engine.dispose()
    return rows
