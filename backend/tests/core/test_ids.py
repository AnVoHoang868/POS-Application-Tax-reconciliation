import uuid
from app.core.ids import new_uuid7


def test_uuid7_version_variant_and_ordering():
    ids = [new_uuid7() for _ in range(2000)]
    assert all(i.version == 7 for i in ids)
    assert all(i.variant == uuid.RFC_4122 for i in ids)
    assert len(set(ids)) == len(ids)
    # time-ordered at millisecond granularity
    stamps = [i.int >> 80 for i in ids]
    assert stamps == sorted(stamps)


async def test_core_entities_use_uuid7(client):
    from tests.helpers import register_store
    o = await register_store(client)
    assert uuid.UUID(o["user"]["id"]).version == 7
    assert uuid.UUID(o["store_id"]).version == 7
    accounts = await client.get("/api/v1/accounts", headers=o["headers"])
    assert uuid.UUID(accounts.json()[0]["id"]).version == 7
    # numeric ids are rejected, not coerced
    bad = await client.get("/api/v1/accounts/1", headers=o["headers"])
    assert bad.status_code == 400
