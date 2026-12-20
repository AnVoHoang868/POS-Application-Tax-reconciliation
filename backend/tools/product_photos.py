"""Upload the demo product photos to the seed store's products (POST /products/{id}/images).

The photos live outside the repo; PHOTOS maps each catalog code to file stems (the first becomes the primary image).
Products are found by the seed SKU "A-<code>". A product that already has images is skipped, so the command can be
run again after a reseed (from backend/, with the project virtualenv):

    POSTAX_API=https://api.postax.app POSTAX_EMAIL=... POSTAX_PASSWORD=... \\
        /home/anvo/POSTAX/.venv/bin/python -m tools.product_photos --dir <photo folder> [--dry-run]

The app shows images with a centre crop in square frames, so every photo is made square first: packshots on a light
background are padded with white (the whole bottle stays visible), photos with a scene are cropped to the centre.
"""
from __future__ import annotations

import argparse
import io
from pathlib import Path

from PIL import Image, ImageStat

from tools.sepay_sandbox import fail, ok, postax

API = "/api/v1"
SKU_PREFIX = "A-"  # seed store A (tools/seedgen)
PHOTOS = {
    "DK01": ["gao"], "DK02": ["gao-2"], "DK03": ["mi-tom", "mi-tom-2"], "DK04": ["mi-ly", "my-ly-2"],
    "DK08": ["duong-2", "duong"], "DK10": ["muoi-2", "muoi"],
    "GV01": ["nuoc-mam", "nuoc-mam-2"], "GV02": ["dau-an"], "GV03": ["dau-an-2"],
    "GV04": ["nuoc-tuong-2", "nuoc-tuong"], "GV05": ["tuong-ot", "tuong-ot-2"],
    "DU01": ["nuoc-loc"], "DU02": ["nuoc-loc-2"], "DU03": ["coca"], "DU04": ["nuoc-cam"],
    "DU05": ["tra-xanh", "tra-xanh-2"], "DU07": ["bia"], "DU08": ["bia-2"], "DU09": ["coca-2"],
    "DU10": ["ca-phe", "ca-phe-2"],
    "SU01": ["sua-tuoi"], "SU02": ["sua-tuoi-2"], "SU03": ["sua-chua", "sua-chua-hu", "sua-chua-hu-2"],
    "SU04": ["sua-chua-2"], "SU05": ["sua-dac", "sua-dac-2"], "SU09": ["trung-ga", "trung-ga-2"],
    "BK01": ["banh-quy-2"], "BK03": ["snack", "snack-2"], "BK05": ["keo", "keo-2"], "BK08": ["banh-quy"],
}  # nuoc-cam-2 is left out: it is a distributor's advert with phone numbers printed on it


def squared(path: Path) -> bytes:
    with Image.open(path) as source:
        image = source.convert("RGB")
    width, height = image.size
    if width != height:
        gray = image.convert("L")
        # only the two edges that the white bars will touch must be light
        edges = ([(0, 0, width, 3), (0, height - 3, width, height)] if width > height
                 else [(0, 0, 3, height), (width - 3, 0, width, height)])
        side = max(width, height)
        if min(ImageStat.Stat(gray.crop(box)).mean[0] for box in edges) > 235:
            canvas = Image.new("RGB", (side, side), "white")
            canvas.paste(image, ((side - width) // 2, (side - height) // 2))
            image = canvas
        else:
            side = min(width, height)
            left, top = (width - side) // 2, (height - side) // 2
            image = image.crop((left, top, left + side, top + side))
    buffer = io.BytesIO()
    image.save(buffer, "JPEG", quality=92)
    return buffer.getvalue()


def main() -> None:
    parser = argparse.ArgumentParser(prog="python -m tools.product_photos", description=__doc__.split("\n\n")[0])
    parser.add_argument("--dir", type=Path, required=True, help="thư mục ảnh (tên tệp như trong PHOTOS, đuôi .jpg)")
    parser.add_argument("--dry-run", action="store_true", help="chỉ in kế hoạch, không tải lên")
    args = parser.parse_args()
    missing = [stem for stems in PHOTOS.values() for stem in stems if not (args.dir / f"{stem}.jpg").is_file()]
    if missing:
        fail(f"thiếu ảnh trong {args.dir}: {', '.join(missing)}")

    client = postax()
    products, cursor = {}, None
    while True:
        page = ok(client.get(f"{API}/products", params={"limit": 200, **({"cursor": cursor} if cursor else {})}))
        products.update((p["sku"], p) for p in page["items"])
        cursor = page.get("next_cursor")
        if not cursor:
            break

    uploaded, already = 0, 0
    for code, stems in PHOTOS.items():
        product = products.get(SKU_PREFIX + code)
        if product is None:
            print(f"  bỏ qua {code}: không có sản phẩm SKU {SKU_PREFIX}{code}")
            continue
        if product["images"]:
            already += 1
            continue
        for stem in stems:
            if not args.dry_run:
                ok(client.post(f"{API}/products/{product['id']}/images",
                               files={"file": (f"{stem}.jpg", squared(args.dir / f"{stem}.jpg"), "image/jpeg")}), 201)
            uploaded += 1
        print(f"  {code} {product['name']}: {', '.join(stems)}")
    without = sum(1 for sku, p in products.items() if not p["images"] and sku.removeprefix(SKU_PREFIX) not in PHOTOS)
    print(f"{'Sẽ tải' if args.dry_run else 'Đã tải'} {uploaded} ảnh. {already} sản phẩm đã có ảnh nên bỏ qua. "
          f"{without}/{len(products)} sản phẩm không có ảnh trong bộ này.")


if __name__ == "__main__":
    main()
