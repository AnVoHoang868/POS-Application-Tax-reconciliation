"""Product image storage: validate, compress to WebP, save under MEDIA_DIR (M2-R10)."""
from __future__ import annotations

import io
import os
import uuid

from PIL import Image, UnidentifiedImageError

from app.core.config import settings
from app.core.errors import AppError
from app.core.ids import new_uuid7

MAX_SIDE = 1600


def compress_image(raw: bytes) -> bytes:
    if len(raw) > settings.PRODUCT_IMAGE_MAX_UPLOAD_BYTES:
        raise AppError("IMAGE_TOO_LARGE", "Ảnh quá lớn", 413,
                       {"max_bytes": settings.PRODUCT_IMAGE_MAX_UPLOAD_BYTES})
    try:
        img = Image.open(io.BytesIO(raw))
        img.load()
    except (UnidentifiedImageError, OSError, Image.DecompressionBombError):
        raise AppError("IMAGE_INVALID", "Tệp không phải ảnh hợp lệ", 422)
    if img.format not in ("JPEG", "PNG", "WEBP"):
        raise AppError("IMAGE_INVALID", "Chỉ nhận ảnh JPEG, PNG hoặc WebP", 422)
    img = img.convert("RGBA" if "A" in img.getbands() else "RGB")
    img.thumbnail((MAX_SIDE, MAX_SIDE))
    for quality in (85, 75, 60, 45):
        buf = io.BytesIO()
        img.save(buf, "WEBP", quality=quality, method=4)
        if buf.tell() <= settings.PRODUCT_IMAGE_MAX_BYTES:
            return buf.getvalue()
    raise AppError("IMAGE_TOO_LARGE", "Ảnh vẫn quá lớn sau khi nén", 413,
                   {"max_bytes": settings.PRODUCT_IMAGE_MAX_BYTES})


def save_product_image(store_id: uuid.UUID, product_id: uuid.UUID, data: bytes) -> tuple[uuid.UUID, str]:
    """Write the compressed image; returns (image_id, public_url)."""
    image_id = new_uuid7()
    rel = f"products/{store_id}/{product_id}"
    folder = os.path.join(settings.MEDIA_DIR, rel)
    os.makedirs(folder, exist_ok=True)
    with open(os.path.join(folder, f"{image_id}.webp"), "wb") as f:
        f.write(data)
    return image_id, f"{settings.MEDIA_URL}/{rel}/{image_id}.webp"


def delete_product_image_file(image_url: str) -> None:
    prefix = settings.MEDIA_URL.rstrip("/") + "/"
    if not image_url.startswith(prefix):
        return
    path = os.path.join(settings.MEDIA_DIR, image_url[len(prefix):])
    try:
        os.remove(path)
    except OSError:
        pass


AVATAR_SIDE = 512


def compress_avatar(raw: bytes) -> bytes:
    """Validate, center-crop to a square and compress to WebP (ảnh đại diện)."""
    if len(raw) > settings.PRODUCT_IMAGE_MAX_UPLOAD_BYTES:
        raise AppError("IMAGE_TOO_LARGE", "Ảnh quá lớn", 413,
                       {"max_bytes": settings.PRODUCT_IMAGE_MAX_UPLOAD_BYTES})
    try:
        img = Image.open(io.BytesIO(raw))
        img.load()
    except (UnidentifiedImageError, OSError, Image.DecompressionBombError):
        raise AppError("IMAGE_INVALID", "Tệp không phải ảnh hợp lệ", 422)
    if img.format not in ("JPEG", "PNG", "WEBP"):
        raise AppError("IMAGE_INVALID", "Chỉ nhận ảnh JPEG, PNG hoặc WebP", 422)
    img = img.convert("RGBA" if "A" in img.getbands() else "RGB")
    side = min(img.size)
    left, top = (img.width - side) // 2, (img.height - side) // 2
    img = img.crop((left, top, left + side, top + side))
    if side > AVATAR_SIDE:
        img = img.resize((AVATAR_SIDE, AVATAR_SIDE), Image.LANCZOS)
    for quality in (85, 70, 55, 40):
        buf = io.BytesIO()
        img.save(buf, "WEBP", quality=quality, method=4)
        if buf.tell() <= settings.PRODUCT_IMAGE_MAX_BYTES:
            return buf.getvalue()
    raise AppError("IMAGE_TOO_LARGE", "Ảnh vẫn quá lớn sau khi nén", 413,
                   {"max_bytes": settings.PRODUCT_IMAGE_MAX_BYTES})


def save_avatar(store_id: uuid.UUID, user_id: uuid.UUID, data: bytes) -> str:
    """Write the compressed avatar; returns its public URL (tên tệp mới mỗi lần để tránh cache cũ)."""
    rel = f"avatars/{store_id}/{user_id}"
    folder = os.path.join(settings.MEDIA_DIR, rel)
    os.makedirs(folder, exist_ok=True)
    name = f"{new_uuid7()}.webp"
    with open(os.path.join(folder, name), "wb") as f:
        f.write(data)
    return f"{settings.MEDIA_URL}/{rel}/{name}"
