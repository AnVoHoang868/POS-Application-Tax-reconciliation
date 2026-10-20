"""M4 - loyalty points (M4-R2, invariant I-08, acceptance 5)."""
import uuid

import pytest
from httpx import AsyncClient
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine
from sqlalchemy.pool import NullPool

from app.core.config import settings
from app.core.errors import AppError
from app.services.loyalty import LoyaltyConfig, adjust_points, loyalty_config
from tests.helpers import db_execute, register_store


async def _customer(client, o):
    res = await client.post("/api/v1/customers", headers=o["headers"], json={"name": "Khách điểm"})
    assert res.status_code == 201
    return res.json()["id"]


def _factory():
    engine = create_async_engine(settings.DATABASE_URL, poolclass=NullPool)
    return engine, async_sessionmaker(bind=engine, class_=AsyncSession, expire_on_commit=False)


@pytest.mark.asyncio
async def test_points_cannot_go_negative(client: AsyncClient):
    """Acceptance 5: a customer with 100 points cannot use 150."""
    o = await register_store(client)
    cid, sid = uuid.UUID(await _customer(client, o)), uuid.UUID(o["store_id"])
    engine, factory = _factory()
    async with factory() as s:
        assert await adjust_points(s, sid, cid, 100) == 100
        await s.commit()
        with pytest.raises(AppError) as e:
            await adjust_points(s, sid, cid, -150)
        assert e.value.code == "LOYALTY_POINTS_INSUFFICIENT" and e.value.status_code == 422
        await s.rollback()
        assert await adjust_points(s, sid, cid, -40) == 60
        await s.commit()
    await engine.dispose()
    detail = (await client.get(f"/api/v1/customers/{cid}", headers=o["headers"])).json()
    assert detail["loyalty_points"] == 60


@pytest.mark.asyncio
async def test_points_respect_store_and_deleted_customer(client: AsyncClient):
    o1, o2 = await register_store(client), await register_store(client)
    cid = uuid.UUID(await _customer(client, o1))
    engine, factory = _factory()
    async with factory() as s:
        with pytest.raises(AppError) as e:
            await adjust_points(s, uuid.UUID(o2["store_id"]), cid, 10)
        assert e.value.code == "NOT_FOUND"
        await s.rollback()
        await client.delete(f"/api/v1/customers/{cid}", headers=o1["headers"])
        with pytest.raises(AppError) as e:
            await adjust_points(s, uuid.UUID(o1["store_id"]), cid, 10)
        assert e.value.code == "NOT_FOUND"
    await engine.dispose()


@pytest.mark.asyncio
async def test_database_rejects_negative_points(client: AsyncClient):
    o = await register_store(client)
    cid = await _customer(client, o)
    with pytest.raises(IntegrityError):
        await db_execute("UPDATE customers SET loyalty_points = -1 WHERE id = :i", i=cid)


def test_loyalty_config_is_off_until_both_keys_are_set():
    assert loyalty_config(None).enabled is False
    assert loyalty_config({"loyalty_earn_per_amount": 10_000}).enabled is False
    assert loyalty_config({"loyalty_redeem_value": 1_000}).enabled is False
    cfg = loyalty_config({"loyalty_earn_per_amount": 10_000, "loyalty_redeem_value": 1_000})
    assert cfg.enabled is True
    assert cfg.points_earned(95_000) == 9 and cfg.points_earned(0) == 0 and cfg.points_earned(-5) == 0
    assert cfg.redeem_amount(20) == 20_000 and cfg.redeem_amount(0) == 0
    off = LoyaltyConfig()
    assert off.points_earned(1_000_000) == 0 and off.redeem_amount(50) == 0


@pytest.mark.asyncio
async def test_store_settings_accept_loyalty_keys(client: AsyncClient):
    o = await register_store(client)
    res = await client.put("/api/v1/store/settings", headers=o["headers"],
                           json={"loyalty_earn_per_amount": 10_000, "loyalty_redeem_value": 1_000})
    assert res.status_code == 200
    got = (await client.get("/api/v1/store/settings", headers=o["headers"])).json()
    assert got["loyalty_earn_per_amount"] == 10_000 and got["loyalty_redeem_value"] == 1_000
    bad = await client.put("/api/v1/store/settings", headers=o["headers"], json={"loyalty_earn_per_amount": 0})
    assert bad.status_code == 400
