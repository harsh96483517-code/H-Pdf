#!/usr/bin/env python3
import argparse
import hashlib
import io
import sys
import zlib
from pathlib import Path

from PIL import Image, ImageOps

PAGE_WIDTH = 504
COVER_PIXELS = 1000
MIN_PAGES = 180
MAX_PAGES = 620
IMAGE_TYPES = {".jpg", ".jpeg", ".png", ".webp"}


def _text(value):
    return "(" + value.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)") + ")"


def _info_text(value):
    if value.isascii():
        return _text(value)
    return "<FEFF" + value.encode("utf-16-be").hex().upper() + ">"


def _pdf(objects):
    out = bytearray(b"%PDF-1.7\n%\xe2\xe3\xcf\xd3\n")
    offsets = []
    for number, body in enumerate(objects, start=1):
        offsets.append(len(out))
        out += f"{number} 0 obj\n".encode() + body + b"\nendobj\n"
    start = len(out)
    out += f"xref\n0 {len(objects) + 1}\n0000000000 65535 f \n".encode()
    for offset in offsets:
        out += f"{offset:010d} 00000 n \n".encode()
    out += f"trailer\n<< /Size {len(objects) + 1} /Root 1 0 R /Info 2 0 R >>\nstartxref\n{start}\n%%EOF\n".encode()
    return bytes(out)


def _stream(data, extra=""):
    return f"<< /Length {len(data)} {extra}>>\nstream\n".encode() + data + b"\nendstream"


def book(cover, title, pages=None, size=None):
    image = Image.open(cover).convert("RGB")
    page_width, page_height = size or (PAGE_WIDTH, round(PAGE_WIDTH * image.height / image.width))
    height = round(COVER_PIXELS * page_height / page_width)
    image = ImageOps.fit(image, (COVER_PIXELS, height), Image.LANCZOS)
    jpeg = io.BytesIO()
    image.save(jpeg, "JPEG", quality=92)
    seed = int(hashlib.sha256(title.encode()).hexdigest(), 16)
    pages = pages or MIN_PAGES + seed % (MAX_PAGES - MIN_PAGES)
    box = f"[0 0 {page_width} {page_height}]"

    objects = [b"", b"", b"", b"", b"", b""]
    objects[1] = f"<< /Title {_info_text(title)} >>".encode()
    objects[3] = b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"
    objects[4] = _stream(
        jpeg.getvalue(),
        f"/Type /XObject /Subtype /Image /Width {COVER_PIXELS} /Height {height} "
        "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode ",
    )
    objects[5] = _stream(f"q {page_width} 0 0 {page_height} 0 0 cm /Cover Do Q".encode())
    kids = [len(objects) + 1]
    objects.append(
        f"<< /Type /Page /Parent 3 0 R /MediaBox {box} /Contents 6 0 R "
        "/Resources << /XObject << /Cover 5 0 R >> >> >>".encode()
    )
    for number in range(2, pages + 1):
        lines = [f"BT /F 16 Tf 54 {page_height - 90} Td {_text(title)} Tj ET"]
        lines += [f"0.86 g 54 {y} {page_width - 108 - (seed >> (y % 40)) % 90} 7 re f"
                  for y in range(page_height - 140, 80, -22)]
        lines.append(f"0 g BT /F 10 Tf {page_width / 2 - 8:.0f} 44 Td ({number}) Tj ET")
        content = len(objects) + 1
        objects.append(_stream(zlib.compress("\n".join(lines).encode()), "/Filter /FlateDecode "))
        kids.append(len(objects) + 1)
        objects.append(
            f"<< /Type /Page /Parent 3 0 R /MediaBox {box} /Contents {content} 0 R "
            "/Resources << /Font << /F 4 0 R >> >> >>".encode()
        )
    objects[0] = b"<< /Type /Catalog /Pages 3 0 R >>"
    objects[2] = f"<< /Type /Pages /Count {pages} /Kids [{' '.join(f'{kid} 0 R' for kid in kids)}] >>".encode()
    return _pdf(objects)


def recovered(cover, title, source):
    try:
        from pypdf import PdfReader, PdfWriter
    except ImportError:
        sys.exit(f"{source.name}: putting a cover on an existing PDF needs pypdf (pip install pypdf)")
    writer = PdfWriter()
    writer.append(PdfReader(source))
    first = writer.pages[0].mediabox
    size = (round(float(first.width)), round(float(first.height)))
    front = PdfReader(io.BytesIO(book(cover, title, pages=1, size=size))).pages[0]
    writer.remove_page(0)
    writer.insert_page(front, 0)
    writer.add_metadata({"/Title": title})
    out = io.BytesIO()
    writer.write(out)
    return out.getvalue()


def photo_page(cover, title="Reading in the Dark"):
    image = Image.open(cover).convert("RGB")
    image.thumbnail((900, 1200))
    jpeg = io.BytesIO()
    image.save(jpeg, "JPEG", quality=90)
    width, height = 504, 720
    lines = [f"BT /F 18 Tf 54 660 Td {_text(title)} Tj ET"]
    y = 630
    for line in ("Dark pages turn text white on black, while a photo",
                 "can keep its real colors, so pictures still look right at night."):
        lines.append(f"BT /F 11 Tf 54 {y} Td {_text(line)} Tj ET")
        y -= 16
    image_width = 300
    image_height = round(image_width * image.height / image.width)
    lines.append(f"q {image_width} 0 0 {image_height} {(width - image_width) / 2:.0f} {y - 14 - image_height} cm /Im Do Q")
    y -= 30 + image_height
    for line in ("Keep Image Colors in Dark Pages decides which of the two you get.",):
        lines.append(f"BT /F 11 Tf 54 {y} Td {_text(line)} Tj ET")
        y -= 16
    objects = [
        b"<< /Type /Catalog /Pages 3 0 R >>",
        f"<< /Title {_info_text(title)} >>".encode(),
        b"<< /Type /Pages /Count 1 /Kids [7 0 R] >>",
        b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
        _stream(jpeg.getvalue(), f"/Type /XObject /Subtype /Image /Width {image.width} /Height {image.height} "
                                 "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode "),
        _stream(zlib.compress("\n".join(lines).encode()), "/Filter /FlateDecode "),
        f"<< /Type /Page /Parent 3 0 R /MediaBox [0 0 {width} {height}] /Contents 6 0 R "
        "/Resources << /Font << /F 4 0 R >> /XObject << /Im 5 0 R >> >> >>".encode(),
    ]
    return _pdf(objects)


def main():
    parser = argparse.ArgumentParser(
        description="Builds one demo PDF per cover image. The image name is the book title. "
                    "A PDF with the same name beside the image keeps its pages and gets the cover as page 1."
    )
    parser.add_argument("--covers", type=Path, required=True, help="folder of cover images")
    parser.add_argument("--out", type=Path, required=True, help="folder the PDFs are written to")
    parser.add_argument("--photo-page", type=Path,
                        help="also write a one page PDF with text and a photo inline, for the dark_photos scene")
    parser.add_argument("--photo", type=Path, help="photo for --photo-page, the Eloquent JavaScript cover by default")
    arguments = parser.parse_args()

    covers = sorted(path for path in arguments.covers.iterdir() if path.suffix.lower() in IMAGE_TYPES)
    if not covers:
        parser.error(f"no cover images in {arguments.covers}")
    arguments.out.mkdir(parents=True, exist_ok=True)
    for cover in covers:
        target = arguments.out / f"{cover.stem}.pdf"
        source = cover.with_suffix(".pdf")
        target.write_bytes(recovered(cover, cover.stem, source) if source.exists() else book(cover, cover.stem))
        print(f"wrote {target}  {target.stat().st_size // 1024} KB")
    if arguments.photo_page:
        arguments.photo_page.parent.mkdir(parents=True, exist_ok=True)
        photo = arguments.photo or next((cover for cover in covers if cover.stem == "Eloquent JavaScript"), covers[0])
        arguments.photo_page.write_bytes(photo_page(photo))
        print(f"wrote {arguments.photo_page}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
