import io
import os
import uuid

import pytest
from httpx import AsyncClient
from PIL import Image

from app.core.config import settings
from tests.helpers import login, ready_staff, register_store

ME = "/api/v1/auth/me"


def png_bytes(size=(300, 200), color=(10, 120, 130)) -> bytes:
    buf = io.BytesIO()
    Image.new("RGB", size, color).save(buf, "PNG")
    return buf.getvalue()


@pytest.mark.asyncio
async def test_staff_can_update_own_name_and_phone(client: AsyncClient):
    o = await register_store(client)
    s = await ready_staff(client, o["headers"])
    res = await client.patch(ME, headers=s["headers"], json={"full_name": "  Nguyễn Văn B  ", "phone": "0901234567"})
    assert res.status_code == 200, res.text
    body = res.json()
    assert body["full_name"] == "Nguyễn Văn B" and body["phone"] == "0901234567"
    assert body["email"] == s["email"] and body["role"] == "STAFF"
    me = await client.get(ME, headers=s["headers"])
    assert me.json()["user"]["full_name"] == "Nguyễn Văn B"


@pytest.mark.asyncio
async def test_update_profile_validation_and_clear_phone(client: AsyncClient):
    o = await register_store(client)
    bad = await client.patch(ME, headers=o["headers"], json={"phone": "123"})
    assert bad.status_code == 400 and bad.json()["code"] == "VALIDATION_FAILED"
    short = await client.patch(ME, headers=o["headers"], json={"full_name": "A"})
    assert short.status_code == 400
    # chỉ gửi họ tên: giữ nguyên số điện thoại
    keep = await client.patch(ME, headers=o["headers"], json={"full_name": "Chủ Mới"})
    assert keep.status_code == 200 and keep.json()["phone"] == o["user"]["phone"]
    # gửi phone rỗng: xóa số
    cleared = await client.patch(ME, headers=o["headers"], json={"phone": ""})
    assert cleared.status_code == 200 and cleared.json()["phone"] is None
    # vai trò không đổi được qua endpoint này
    await client.patch(ME, headers=o["headers"], json={"role": "STAFF"})
    me = await client.get(ME, headers=o["headers"])
    assert me.json()["user"]["role"] == "ADMIN"


@pytest.mark.asyncio
async def test_change_own_email_needs_password_and_unique(client: AsyncClient):
    o = await register_store(client)
    s = await ready_staff(client, o["headers"])
    new = f"moi_{uuid.uuid4().hex[:6]}@test.com"
    no_pw = await client.patch(ME, headers=s["headers"], json={"email": new})
    assert no_pw.status_code == 401 and no_pw.json()["code"] == "AUTH_INVALID_CREDENTIALS"
    wrong = await client.patch(ME, headers=s["headers"], json={"email": new, "current_password": "Sai12345"})
    assert wrong.status_code == 401
    dup = await client.patch(ME, headers=s["headers"], json={"email": o["email"], "current_password": s["password"]})
    assert dup.status_code == 409 and dup.json()["code"] == "EMAIL_ALREADY_USED"
    bad = await client.patch(ME, headers=s["headers"], json={"email": "khong-hop-le", "current_password": s["password"]})
    assert bad.status_code == 400
    ok = await client.patch(ME, headers=s["headers"], json={"email": new.upper(), "current_password": s["password"]})
    assert ok.status_code == 200 and ok.json()["email"] == new
    # đăng nhập bằng email mới; giữ nguyên email thì không cần mật khẩu
    assert (await login(client, new, s["password"])).status_code == 200
    same = await client.patch(ME, headers=s["headers"], json={"email": new, "full_name": "Tên Mới"})
    assert same.status_code == 200


@pytest.mark.asyncio
async def test_update_profile_requires_auth(client: AsyncClient):
    assert (await client.patch(ME, json={"full_name": "Abc"})).status_code == 401


@pytest.mark.asyncio
async def test_upload_avatar_square_webp_and_replace_old_file(client: AsyncClient):
    o = await register_store(client)
    s = await ready_staff(client, o["headers"])
    r1 = await client.post(f"{ME}/avatar", headers=s["headers"],
                           files={"file": ("a.png", png_bytes(), "image/png")})
    assert r1.status_code == 200, r1.text
    url1 = r1.json()["avatar"]
    assert url1.startswith(f"{settings.MEDIA_URL}/avatars/") and url1.endswith(".webp")
    path1 = os.path.join(settings.MEDIA_DIR, url1[len(settings.MEDIA_URL) + 1:])
    assert os.path.exists(path1)
    with Image.open(path1) as im:
        assert im.size[0] == im.size[1] == 200  # cắt vuông theo cạnh ngắn

    r2 = await client.post(f"{ME}/avatar", headers=s["headers"],
                           files={"file": ("b.png", png_bytes(size=(900, 900)), "image/png")})
    assert r2.status_code == 200
    url2 = r2.json()["avatar"]
    assert url2 != url1 and not os.path.exists(path1)
    me = await client.get(ME, headers=s["headers"])
    assert me.json()["user"]["avatar"] == url2


@pytest.mark.asyncio
async def test_upload_avatar_rejects_non_image(client: AsyncClient):
    o = await register_store(client)
    res = await client.post(f"{ME}/avatar", headers=o["headers"],
                            files={"file": ("x.txt", b"not an image", "text/plain")})
    assert res.status_code == 422 and res.json()["code"] == "IMAGE_INVALID"
