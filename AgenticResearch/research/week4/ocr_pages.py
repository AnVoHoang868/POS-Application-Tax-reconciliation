"""OCR a page range of a scanned PDF into plain text, for VERIFYING texts rebuilt from official sources.

Not a corpus source: chunks never come from OCR. `consolidate.py` diffs its rebuilt text against this output, and
long disagreements point at a provision the rebuild got wrong (or one amended by a document we lack as text).

Setup measured on NĐ 174/2016 pages 3-5 (2026-11-05): EasyOCR finds the text lines, VietOCR reads them, about 96%
of words right on a page checked by hand; typical errors are a wrong tone mark and a dropped dot after "1".
EasyOCR's slanted (`free`) boxes must be kept, and VietOCR's default image_max_width must not be raised.

Usage:  .venv/bin/python research/week4/ocr_pages.py file.pdf first last out.txt
"""
from __future__ import annotations

import subprocess
import sys
import tempfile
from pathlib import Path

import easyocr
from PIL import Image
from vietocr.tool.config import Cfg
from vietocr.tool.predictor import Predictor


def boxes_of(reader: easyocr.Reader, path: str) -> list[list[float]]:
    """[x_min, x_max, y_min, y_max] for every detected text segment, slanted ones included."""
    horizontal, free = (x[0] for x in reader.detect(path, add_margin=0.08))
    slanted = [[min(p[0] for p in q), max(p[0] for p in q), min(p[1] for p in q), max(p[1] for p in q)] for q in free]
    return [list(map(float, b)) for b in horizontal] + slanted


def lines_of(boxes: list[list[float]]) -> list[list[list[float]]]:
    """Group segments into text lines (vertical centres closer than half a line height), left to right."""
    lines: list[list[list[float]]] = []
    for b in sorted(boxes, key=lambda b: (b[2] + b[3]) / 2):
        centre, height = (b[2] + b[3]) / 2, b[3] - b[2]
        if lines:
            last = lines[-1]
            last_centre = sum((x[2] + x[3]) / 2 for x in last) / len(last)
            if abs(centre - last_centre) < height / 2:
                last.append(b)
                continue
        lines.append([b])
    return [sorted(line, key=lambda b: b[0]) for line in lines]


def main(pdf: str, first: int, last: int, out: str) -> None:
    cfg = Cfg.load_config_from_name("vgg_transformer")
    cfg["device"] = "cuda"
    cfg["predictor"]["beamsearch"] = False
    reader, recogniser = easyocr.Reader(["vi"], gpu=True, verbose=False), Predictor(cfg)
    pages = []
    with tempfile.TemporaryDirectory() as tmp:
        subprocess.run(["pdftoppm", "-r", "300", "-png", "-f", str(first), "-l", str(last), pdf, f"{tmp}/p"], check=True)
        for image_path in sorted(Path(tmp).glob("p-*.png")):
            image = Image.open(image_path).convert("RGB")
            text_lines = []
            for line in lines_of(boxes_of(reader, str(image_path))):
                crops = [image.crop((b[0], b[2], b[1], b[3])) for b in line]
                text_lines.append(" ".join(t.strip() for t in recogniser.predict_batch(crops) if t.strip()))
            pages.append("\n".join(text_lines))
            print(f"  {image_path.name}: {len(text_lines)} lines", flush=True)
    Path(out).write_text("\n\f\n".join(pages), encoding="utf-8")
    print(f"wrote {out} ({len(pages)} pages)")


if __name__ == "__main__":
    if len(sys.argv) != 5:
        raise SystemExit(__doc__)
    main(sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), sys.argv[4])
