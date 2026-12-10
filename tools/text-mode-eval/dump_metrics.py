#!/usr/bin/env python3
from __future__ import annotations

import argparse
import ctypes
import json
import math
import re
import struct
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

VALUES_PER_CHAR = 11
FONT_NAME_BUFFER = 256
HEADING_TYPE = re.compile(r"^H([1-6])?$")
STRUCT_ELEMENT_BUDGET = 20000
STRUCT_DEPTH_LIMIT = 60
HEADING_TAG_MAX_DEPTH = 64
HEADING_TAG_MAX_STEPS = 1000000
OUTLINE_DEPTH_LIMIT = 65
PDFACTION_GOTO = 1
OBJECT_REGION_MAX_FORM_DEPTH = 8
OBJECT_REGION_MAX_VISITS = 20000
OBJECT_REGION_MAX_CLIP_SEGMENTS = 4096
OBJECT_REGION_MAX_CLIP_POINTS = 200000
OBJECT_REGION_KIND_IMAGE = 1
OBJECT_REGION_KIND_PATH = 2
PAGEOBJ_TEXT = 1
PAGEOBJ_PATH = 2
PAGEOBJ_IMAGE = 3
PAGEOBJ_FORM = 5
FILLMODE_NONE = 0
FLOAT32 = struct.Struct("<f")


def parser() -> argparse.ArgumentParser:
    result = argparse.ArgumentParser(
        prog="tools/text-mode-eval/dump_metrics.py",
        description="Dump per page character metrics of PDFs, in the text mode layout of 11 values per "
                    "character, the per character heading tag level of the app's native call as a separate array, "
                    "the image and path object rectangles of the app's native call with the crop box and rotation, "
                    "heading tags as ground truth and one document record per PDF with its outline. "
                    "Each PDF is read in its own subprocess.",
    )
    result.add_argument("--corpus", type=Path, help="folder of PDF files")
    result.add_argument("--out", type=Path, help="folder that receives one JSON file per page")
    result.add_argument("--every", type=int, default=1, help="take every Nth PDF of the sorted file list")
    result.add_argument("--pages", type=int, default=4, help="pages per PDF, from the first page")
    result.add_argument("--timeout", type=float, default=60.0, help="seconds per PDF before its subprocess is killed")
    result.add_argument("--jobs", type=int, default=8, help="PDFs read at the same time")
    result.add_argument("--one", type=Path, help=argparse.SUPPRESS)
    return result


def compact(value: float):
    if not math.isfinite(value):
        return 0
    try:
        packed = FLOAT32.pack(value)
    except OverflowError:
        return 0
    single = FLOAT32.unpack(packed)[0]
    if single.is_integer() and abs(single) < 2 ** 53:
        return int(single)
    for digits in range(6, 10):
        candidate = float("%.*g" % (digits, single))
        if FLOAT32.pack(candidate) == packed:
            return candidate
    return single


def char_values(raw, text_page, font_names: list[str], font_index: dict[str, int]) -> list:
    count = raw.FPDFText_CountChars(text_page)
    loose = raw.FS_RECTF()
    left, right, bottom, top = (ctypes.c_double() for _ in range(4))
    matrix = raw.FS_MATRIX()
    flags = ctypes.c_int()
    buffer = ctypes.create_string_buffer(FONT_NAME_BUFFER)
    values: list = []
    for index in range(max(count, 0)):
        if raw.FPDFText_GetLooseCharBox(text_page, index, loose):
            box = (loose.left, loose.bottom, loose.right, loose.top)
        elif raw.FPDFText_GetCharBox(text_page, index, left, right, bottom, top):
            box = (left.value, bottom.value, right.value, top.value)
        else:
            box = (0.0, 0.0, 0.0, 0.0)
        flags.value = -1
        length = raw.FPDFText_GetFontInfo(text_page, index, buffer, FONT_NAME_BUFFER, ctypes.byref(flags))
        if length == 0:
            font_flags = -1
            name_index = -1
        else:
            font_flags = flags.value
            if length > FONT_NAME_BUFFER:
                larger = ctypes.create_string_buffer(length)
                raw.FPDFText_GetFontInfo(text_page, index, larger, length, None)
                name = larger.raw[:length - 1].decode("utf-8", "replace")
            else:
                name = buffer.raw[:length - 1].decode("utf-8", "replace")
            name_index = font_index.get(name)
            if name_index is None:
                name_index = len(font_names)
                font_index[name] = name_index
                font_names.append(name)
        font_size = raw.FPDFText_GetFontSize(text_page, index)
        if raw.FPDFText_GetMatrix(text_page, index, ctypes.byref(matrix)):
            effective_size = font_size * math.sqrt(matrix.c * matrix.c + matrix.d * matrix.d)
        else:
            effective_size = 0.0
        values.extend(compact(value) for value in box)
        values.append(compact(font_size))
        values.append(int(raw.FPDFText_GetFontWeight(text_page, index)))
        values.append(int(raw.FPDFText_GetUnicode(text_page, index)))
        values.append(compact(raw.FPDFText_GetCharAngle(text_page, index)))
        values.append(int(font_flags))
        values.append(compact(effective_size))
        values.append(name_index)
    return values


def element_type(raw, element) -> str:
    buffer = ctypes.create_string_buffer(256)
    length = raw.FPDF_StructElement_GetType(element, buffer, 256)
    if length <= 2:
        return ""
    return buffer.raw[:min(length, 256) - 2].decode("utf-16-le", "replace")


def element_actual_text(raw, element) -> str:
    length = raw.FPDF_StructElement_GetActualText(element, None, 0)
    if length <= 2:
        return ""
    buffer = ctypes.create_string_buffer(length)
    raw.FPDF_StructElement_GetActualText(element, buffer, length)
    return buffer.raw[:length - 2].decode("utf-16-le", "replace")


def collect_marked_content(raw, element, ids: set[int], budget: list[int], depth: int) -> None:
    if depth > STRUCT_DEPTH_LIMIT or budget[0] <= 0:
        return
    budget[0] -= 1
    for index in range(max(raw.FPDF_StructElement_GetMarkedContentIdCount(element), 0)):
        marked = raw.FPDF_StructElement_GetMarkedContentIdAtIndex(element, index)
        if marked >= 0:
            ids.add(marked)
    for index in range(max(raw.FPDF_StructElement_CountChildren(element), 0)):
        child = raw.FPDF_StructElement_GetChildAtIndex(element, index)
        if child:
            collect_marked_content(raw, child, ids, budget, depth + 1)


def find_headings(raw, element, found: list, budget: list[int], depth: int) -> None:
    if depth > STRUCT_DEPTH_LIMIT or budget[0] <= 0:
        return
    budget[0] -= 1
    kind = element_type(raw, element)
    match = HEADING_TYPE.match(kind)
    if match:
        ids: set[int] = set()
        collect_marked_content(raw, element, ids, budget, depth)
        found.append((kind, int(match.group(1) or 0), ids, element_actual_text(raw, element)))
        return
    for index in range(max(raw.FPDF_StructElement_CountChildren(element), 0)):
        child = raw.FPDF_StructElement_GetChildAtIndex(element, index)
        if child:
            find_headings(raw, child, found, budget, depth + 1)


def heading_text(raw, text_page, ids: set[int], marked_by_char: list[int]) -> str:
    pieces: list[str] = []
    for index, marked in enumerate(marked_by_char):
        if marked not in ids:
            continue
        code = raw.FPDFText_GetUnicode(text_page, index)
        if code in (0x0D, 0x0A, 0xFFFE, 0x02):
            pieces.append(" ")
        elif code > 0:
            pieces.append(chr(code))
    return re.sub(r"\s+", " ", "".join(pieces)).strip()


def count_figures(raw, element, budget: list[int], depth: int) -> int:
    if depth > STRUCT_DEPTH_LIMIT or budget[0] <= 0:
        return 0
    budget[0] -= 1
    found = 1 if element_type(raw, element) == "Figure" else 0
    for index in range(max(raw.FPDF_StructElement_CountChildren(element), 0)):
        child = raw.FPDF_StructElement_GetChildAtIndex(element, index)
        if child:
            found += count_figures(raw, child, budget, depth + 1)
    return found


def figure_tags(raw, page) -> int:
    tree = raw.FPDF_StructTree_GetForPage(page)
    if not tree:
        return 0
    try:
        budget = [STRUCT_ELEMENT_BUDGET]
        found = 0
        for index in range(max(raw.FPDF_StructTree_CountChildren(tree), 0)):
            element = raw.FPDF_StructTree_GetChildAtIndex(tree, index)
            if element:
                found += count_figures(raw, element, budget, 0)
        return found
    finally:
        raw.FPDF_StructTree_Close(tree)


def page_headings(raw, page, text_page) -> tuple[bool, list[dict]]:
    tree = raw.FPDF_StructTree_GetForPage(page)
    if not tree:
        return False, []
    try:
        children = max(raw.FPDF_StructTree_CountChildren(tree), 0)
        found: list = []
        budget = [STRUCT_ELEMENT_BUDGET]
        for index in range(children):
            element = raw.FPDF_StructTree_GetChildAtIndex(tree, index)
            if element:
                find_headings(raw, element, found, budget, 0)
        if not found:
            return children > 0, []
        count = max(raw.FPDFText_CountChars(text_page), 0)
        object_marks: dict[int, int] = {}
        marked_by_char: list[int] = []
        for index in range(count):
            text_object = raw.FPDFText_GetTextObject(text_page, index)
            address = ctypes.cast(text_object, ctypes.c_void_p).value if text_object else None
            if address is None:
                marked_by_char.append(-1)
                continue
            if address not in object_marks:
                object_marks[address] = raw.FPDFPageObj_GetMarkedContentID(text_object)
            marked_by_char.append(object_marks[address])
        headings = []
        for kind, level, ids, actual in found:
            text = heading_text(raw, text_page, ids, marked_by_char)
            source = "marked content"
            if not text and actual:
                text = re.sub(r"\s+", " ", actual).strip()
                source = "actual text"
            if text:
                headings.append({"type": kind, "level": level, "text": text, "source": source})
        return children > 0, headings
    finally:
        raw.FPDF_StructTree_Close(tree)


class HeadingTagWalk:
    def __init__(self) -> None:
        self.level_by_marked_content_id: dict[int, int] = {}
        self.visited: set[int] = set()
        self.steps_left = HEADING_TAG_MAX_STEPS
        self.failed = False

    def step(self) -> bool:
        if self.failed:
            return False
        self.steps_left -= 1
        if self.steps_left < 0:
            self.failed = True
            return False
        return True

    def add(self, marked_content_id: int, level: int) -> None:
        if marked_content_id >= 0:
            self.level_by_marked_content_id.setdefault(marked_content_id, level)

    def first_visit(self, element) -> bool:
        address = ctypes.cast(element, ctypes.c_void_p).value
        if address in self.visited:
            return False
        self.visited.add(address)
        return True


def struct_element_heading_level(raw, element) -> int:
    buffer = ctypes.create_string_buffer(8)
    length = raw.FPDF_StructElement_GetType(element, buffer, 8)
    if length not in (4, 6):
        return 0
    kind = buffer.raw[:length - 2].decode("utf-16-le", "replace")
    if kind == "H":
        return 1
    if len(kind) == 2 and kind[0] == "H" and kind[1] in "123456":
        return int(kind[1])
    return 0


def collect_heading_marked_content(raw, walk: HeadingTagWalk, element, level: int, depth: int) -> None:
    if depth > HEADING_TAG_MAX_DEPTH or not walk.step():
        return
    if not walk.first_visit(element):
        return
    for index in range(raw.FPDF_StructElement_CountChildren(element)):
        if not walk.step():
            return
        child = raw.FPDF_StructElement_GetChildAtIndex(element, index)
        if child:
            collect_heading_marked_content(raw, walk, child, level, depth + 1)
        else:
            walk.add(raw.FPDF_StructElement_GetChildMarkedContentID(element, index), level)


def find_heading_elements(raw, walk: HeadingTagWalk, element, depth: int) -> None:
    if depth > HEADING_TAG_MAX_DEPTH or not walk.step():
        return
    level = struct_element_heading_level(raw, element)
    if level > 0:
        collect_heading_marked_content(raw, walk, element, level, depth)
        return
    if not walk.first_visit(element):
        return
    for index in range(raw.FPDF_StructElement_CountChildren(element)):
        if not walk.step():
            return
        child = raw.FPDF_StructElement_GetChildAtIndex(element, index)
        if child:
            find_heading_elements(raw, walk, child, depth + 1)


def heading_tag_levels(raw, page, text_page) -> list[int]:
    count = max(raw.FPDFText_CountChars(text_page), 0)
    levels = [0] * count
    if count == 0:
        return levels
    tree = raw.FPDF_StructTree_GetForPage(page)
    if not tree:
        return levels
    walk = HeadingTagWalk()
    try:
        for index in range(raw.FPDF_StructTree_CountChildren(tree)):
            if not walk.step():
                break
            element = raw.FPDF_StructTree_GetChildAtIndex(tree, index)
            if element:
                find_heading_elements(raw, walk, element, 0)
    finally:
        raw.FPDF_StructTree_Close(tree)
    if walk.failed or not walk.level_by_marked_content_id:
        return levels
    page_text_objects = set()
    for index in range(raw.FPDFPage_CountObjects(page)):
        if not walk.step():
            return [0] * count
        page_object = raw.FPDFPage_GetObject(page, index)
        if page_object and raw.FPDFPageObj_GetType(page_object) == PAGEOBJ_TEXT:
            page_text_objects.add(ctypes.cast(page_object, ctypes.c_void_p).value)
    last_address = None
    last_level = 0
    for index in range(count):
        text_object = raw.FPDFText_GetTextObject(text_page, index)
        address = ctypes.cast(text_object, ctypes.c_void_p).value if text_object else None
        if address is None:
            continue
        if address != last_address:
            last_address = address
            marked_content_id = raw.FPDFPageObj_GetMarkedContentID(text_object) if address in page_text_objects else -1
            last_level = walk.level_by_marked_content_id.get(marked_content_id, 0) if marked_content_id >= 0 else 0
        levels[index] = last_level
    return levels


class ObjectRegionWalk:
    def __init__(self) -> None:
        self.visits_left = OBJECT_REGION_MAX_VISITS
        self.clip_points_left = OBJECT_REGION_MAX_CLIP_POINTS
        self.stopped = False
        self.values: list = []

    def step(self) -> bool:
        if self.stopped:
            return False
        if self.visits_left <= 0:
            self.stopped = True
            return False
        self.visits_left -= 1
        return True

    def clip_step(self, points: int) -> bool:
        if self.stopped:
            return False
        self.clip_points_left -= points
        if self.clip_points_left < 0:
            self.stopped = True
            return False
        return True


def concat_matrix(inner, outer):
    a, b, c, d, e, f = inner
    oa, ob, oc, od, oe, of = outer
    return (a * oa + b * oc, a * ob + b * od, c * oa + d * oc, c * ob + d * od,
            e * oa + f * oc + oe, e * ob + f * od + of)


def extend_box(box: list, m, x: float, y: float) -> bool:
    page_x = m[0] * x + m[2] * y + m[4]
    page_y = m[1] * x + m[3] * y + m[5]
    if not math.isfinite(page_x) or not math.isfinite(page_y):
        return False
    box[0] = min(box[0], page_x)
    box[1] = min(box[1], page_y)
    box[2] = max(box[2], page_x)
    box[3] = max(box[3], page_y)
    return True


def empty_box() -> list:
    return [math.inf, math.inf, -math.inf, -math.inf]


def intersect_box(box: list, other) -> bool:
    box[0] = max(box[0], other[0])
    box[1] = max(box[1], other[1])
    box[2] = min(box[2], other[2])
    box[3] = min(box[3], other[3])
    return box[0] < box[2] and box[1] < box[3]


def clip_box(raw, page_object, to_page, box: list, walk: ObjectRegionWalk) -> bool:
    clip = raw.FPDFPageObj_GetClipPath(page_object)
    if not clip:
        return True
    x, y = ctypes.c_float(), ctypes.c_float()
    for path_index in range(raw.FPDFClipPath_CountPaths(clip)):
        segments = raw.FPDFClipPath_CountPathSegments(clip, path_index)
        readable = 0 < segments <= OBJECT_REGION_MAX_CLIP_SEGMENTS
        if not walk.clip_step(1 + segments if readable else 1):
            return False
        if not readable:
            continue
        path_box = empty_box()
        found = False
        for segment_index in range(segments):
            segment = raw.FPDFClipPath_GetPathSegment(clip, path_index, segment_index)
            if not segment or not raw.FPDFPathSegment_GetPoint(segment, x, y):
                continue
            if extend_box(path_box, to_page, x.value, y.value):
                found = True
        if found and not intersect_box(box, path_box):
            return False
    return True


def collect_object_regions(raw, page, form, to_page, inherited_clip, depth: int, walk: ObjectRegionWalk) -> None:
    count = raw.FPDFPage_CountObjects(page) if form is None else raw.FPDFFormObj_CountObjects(form)
    matrix = raw.FS_MATRIX()
    fill_mode = ctypes.c_int()
    stroke = raw.FPDF_BOOL()
    left, bottom, right, top = (ctypes.c_float() for _ in range(4))
    for index in range(count):
        if not walk.step():
            return
        page_object = raw.FPDFPage_GetObject(page, index) if form is None else raw.FPDFFormObj_GetObject(form, index)
        if not page_object:
            continue
        kind = raw.FPDFPageObj_GetType(page_object)
        if kind == PAGEOBJ_FORM:
            if depth >= OBJECT_REGION_MAX_FORM_DEPTH or not raw.FPDFPageObj_GetMatrix(page_object, matrix):
                continue
            clip = list(inherited_clip)
            if not clip_box(raw, page_object, to_page, clip, walk):
                if walk.stopped:
                    return
                continue
            inner = (matrix.a, matrix.b, matrix.c, matrix.d, matrix.e, matrix.f)
            collect_object_regions(raw, page, page_object, concat_matrix(inner, to_page), clip, depth + 1, walk)
            continue
        if kind == PAGEOBJ_IMAGE:
            region_kind = OBJECT_REGION_KIND_IMAGE
        elif kind == PAGEOBJ_PATH:
            fill_mode.value = FILLMODE_NONE
            stroke.value = 0
            if (raw.FPDFPath_GetDrawMode(page_object, fill_mode, stroke)
                    and fill_mode.value == FILLMODE_NONE and not stroke.value):
                continue
            region_kind = OBJECT_REGION_KIND_PATH
        else:
            continue
        if not raw.FPDFPageObj_GetBounds(page_object, left, bottom, right, top):
            continue
        box = empty_box()
        corners = ((left.value, bottom.value), (right.value, bottom.value), (right.value, top.value), (left.value, top.value))
        if not all(extend_box(box, to_page, x, y) for x, y in corners):
            continue
        clip = list(inherited_clip)
        if not clip_box(raw, page_object, to_page, clip, walk):
            if walk.stopped:
                return
            continue
        if not intersect_box(box, clip):
            continue
        walk.values.extend(compact(value) for value in box)
        walk.values.append(region_kind)


def object_regions(raw, page) -> tuple[list, bool]:
    walk = ObjectRegionWalk()
    everywhere = [-math.inf, -math.inf, math.inf, math.inf]
    collect_object_regions(raw, page, None, (1.0, 0.0, 0.0, 1.0, 0.0, 0.0), everywhere, 0, walk)
    return walk.values, walk.stopped


def crop_box(raw, page) -> list:
    box = raw.FS_RECTF()
    if not raw.FPDF_GetPageBoundingBox(page, box):
        return []
    return [compact(box.left), compact(box.bottom), compact(box.right), compact(box.top)]


def bookmark_page(raw, document, bookmark) -> int:
    dest = raw.FPDFBookmark_GetDest(document, bookmark)
    if not dest:
        action = raw.FPDFBookmark_GetAction(bookmark)
        if action and raw.FPDFAction_GetType(action) == PDFACTION_GOTO:
            dest = raw.FPDFAction_GetDest(document, action)
    if not dest:
        return -1
    return int(raw.FPDFDest_GetDestPageIndex(document, dest))


def document_outline(raw, document) -> list[dict]:
    entries = []
    for bookmark in document.get_toc(max_depth=OUTLINE_DEPTH_LIMIT):
        entries.append({
            "title": bookmark.get_title(),
            "depth": bookmark.level,
            "pageIndex": bookmark_page(raw, document.raw, bookmark.raw),
        })
    return entries


def dump_one(path: Path, pages: int) -> int:
    import pypdfium2 as pdfium
    import pypdfium2.raw as raw

    document = pdfium.PdfDocument(str(path))
    page_count = len(document)
    try:
        outline = document_outline(raw, document)
    except Exception as error:
        print("outline failed for %s: %s" % (path.name, error), file=sys.stderr)
        outline = []
    record = {
        "file": path.name,
        "document": True,
        "pageCount": page_count,
        "dumpedPages": list(range(min(page_count, pages))),
        "outline": outline,
    }
    sys.stdout.write(json.dumps(record, ensure_ascii=False, separators=(",", ":")) + "\n")
    for page_index in range(min(page_count, pages)):
        page = document[page_index]
        width, height = page.get_size()
        text_page = page.get_textpage()
        font_names: list[str] = []
        values = char_values(raw, text_page.raw, font_names, {})
        struct_tree, headings = page_headings(raw, page.raw, text_page.raw)
        tag_levels = heading_tag_levels(raw, page.raw, text_page.raw)
        regions, regions_truncated = object_regions(raw, page.raw)
        record = {
            "file": path.name,
            "pageIndex": page_index,
            "pageCount": page_count,
            "pageWidth": compact(width),
            "pageHeight": compact(height),
            "valuesPerChar": VALUES_PER_CHAR,
            "values": values,
            "fontNames": font_names,
            "headingTagLevels": tag_levels,
            "cropBox": crop_box(raw, page.raw),
            "pageRotation": int(raw.FPDFPage_GetRotation(page.raw)),
            "objectRegions": regions,
            "objectRegionsTruncated": regions_truncated,
            "figureTags": figure_tags(raw, page.raw),
            "structTree": struct_tree,
            "headings": headings,
        }
        sys.stdout.write(json.dumps(record, ensure_ascii=False, separators=(",", ":")) + "\n")
        sys.stdout.flush()
        text_page.close()
        page.close()
    document.close()
    return 0


def safe_stem(name: str) -> str:
    return re.sub(r"[^A-Za-z0-9._-]", "_", Path(name).stem)


def run_one(path: Path, options) -> tuple[str, int, str]:
    command = [sys.executable, "-I", str(Path(__file__).resolve()), "--one", str(path), "--pages", str(options.pages)]
    try:
        process = subprocess.run(command, capture_output=True, timeout=options.timeout, cwd="/")
    except subprocess.TimeoutExpired:
        return path.name, 0, "timeout"
    if process.returncode != 0:
        detail = process.stderr.decode("utf-8", "replace").strip().splitlines()
        return path.name, 0, "exit %d %s" % (process.returncode, detail[-1][:120] if detail else "")
    written = 0
    stem = safe_stem(path.name)
    for line in process.stdout.decode("utf-8", "replace").splitlines():
        if not line.strip():
            continue
        record = json.loads(line)
        if record.get("document"):
            target = options.out / ("%s__document.json" % stem)
            target.write_text(line + "\n", encoding="utf-8")
            continue
        target = options.out / ("%s__p%04d.json" % (stem, record["pageIndex"]))
        target.write_text(line + "\n", encoding="utf-8")
        written += 1
    return path.name, written, ""


def main(argv: list[str] | None = None) -> int:
    argument_parser = parser()
    options = argument_parser.parse_args(argv)
    if options.one is not None:
        return dump_one(options.one, options.pages)
    if options.corpus is None or options.out is None:
        argument_parser.error("--corpus and --out are required")
    if options.every < 1 or options.pages < 1 or options.jobs < 1:
        argument_parser.error("--every, --pages and --jobs must be at least 1")
    options.corpus = options.corpus.resolve()
    options.out = options.out.resolve()
    files = sorted(path for path in options.corpus.iterdir() if path.suffix.lower() == ".pdf")[::options.every]
    options.out.mkdir(parents=True, exist_ok=True)
    pages = failed = 0
    with ThreadPoolExecutor(options.jobs) as executor:
        for name, written, error in executor.map(lambda path: run_one(path, options), files):
            pages += written
            if error:
                failed += 1
                print("failed %s: %s" % (name, error), file=sys.stderr)
    print("dumped %d pages from %d PDFs, %d PDFs failed" % (pages, len(files), failed))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
