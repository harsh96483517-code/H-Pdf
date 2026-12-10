import hashlib
import os
import re
import zlib

from generators.annotations import PALETTE, _hex6, _pdf_text, _rgb, _underline_ink
from generators.assets import ASSET_DIR, TLCL_NAME, check_tlcl
from lib import manifest
from lib.doc import MJ_TITLE
from lib.pdfwriter import Name, PdfWriter, Raw, Ref, Stream, _serialise
from lib.registry import fixture_group, out_path

FIXTURE = "perf-book-highlights.pdf"
HIGHLIGHT_GROUPS = 150
NOTED_EVERY = 3
UNDERLINE_EVERY = 6
STICKY_NOTES = 20
NOTE_SIDE = 36.0
NOTE_LEFT = 562.0
BODY_LEFT = (107.5, 108.6)
BODY_SIZE = (11.5, 12.5)
LINE_PITCH = (13.5, 14.1)
MIN_LINE_CHARACTERS = 40
DESCENT = 0.25
ASCENT = 0.85
COLOURS = ["YELLOW", "GREEN", "BLUE", "PINK_RED", "ORANGE", "PURPLE"]
WHITESPACE = b" \t\r\n\f\x00"
DELIMITERS = WHITESPACE + b"()<>[]{}/%"


class SourcePdf:
    def __init__(self, data):
        self.data = data
        self.startxref = int(re.search(rb"startxref\s+(\d+)\s+%%EOF\s*$", data).group(1))
        trailer_at = data.index(b"trailer", self.startxref)
        self.trailer = data[trailer_at:data.index(b"startxref", trailer_at)]
        if b"/Prev" in self.trailer or not data[self.startxref:].startswith(b"xref"):
            raise ValueError("the source must have one plain cross reference table")
        self.size = int(re.search(rb"/Size\s+(\d+)", self.trailer).group(1))
        self.offsets = {}
        tokens = data[self.startxref:trailer_at].split()[1:]
        index = 0
        while index < len(tokens):
            first, count = int(tokens[index]), int(tokens[index + 1])
            index += 2
            for number in range(first, first + count):
                if tokens[index + 2] == b"n":
                    self.offsets[number] = int(tokens[index])
                index += 3
        self.unicode_maps = {}

    def body(self, number):
        start = self.offsets[number]
        header = re.compile(rb"\s*\d+\s+\d+\s+obj").match(self.data, start)
        return self.data[header.end():self.data.index(b"endobj", header.end())].strip()

    def stream(self, number):
        body = self.body(number)
        dictionary = body[:body.index(b"stream")]
        start = body.index(b"stream") + len(b"stream")
        if body[start:start + 2] == b"\r\n":
            start += 2
        else:
            start += 1
        length = ref(dictionary, b"Length")
        length = int(self.body(length)) if length is not None else int(
            re.search(rb"/Length\s+(\d+)", dictionary).group(1))
        payload = body[start:start + length]
        if re.search(rb"/Filter\s*/FlateDecode", dictionary):
            payload = zlib.decompress(payload)
        elif b"/Filter" in dictionary:
            raise ValueError(f"object {number} uses a filter this reader does not decode")
        return payload

    def dictionary(self, body, key):
        number = ref(body, key)
        if number is not None:
            return self.body(number)
        found = re.search(rb"/" + key + rb"\s*<<", body)
        return balanced(body, found.end() - 2) if found else b""

    def pages(self):
        found = []

        def walk(number):
            body = self.body(number)
            if re.search(rb"/Type\s*/Pages\b", body):
                kids = re.search(rb"/Kids\s*\[([^\]]*)\]", body).group(1)
                for kid in re.findall(rb"(\d+)\s+\d+\s+R", kids):
                    walk(int(kid))
            else:
                found.append(number)

        walk(ref(self.body(ref(self.trailer, b"Root")), b"Pages"))
        return found

    def unicode_map(self, font_number):
        if font_number in self.unicode_maps:
            return self.unicode_maps[font_number]
        mapping = None
        cmap_number = ref(self.body(font_number), b"ToUnicode")
        if cmap_number is not None:
            mapping = parse_cmap(self.stream(cmap_number).decode("latin-1"))
        self.unicode_maps[font_number] = mapping
        return mapping

    def page_contents(self, page_number):
        body = self.body(page_number)
        found = re.search(rb"/Contents\s*\[([^\]]*)\]", body)
        numbers = ([int(n) for n in re.findall(rb"(\d+)\s+\d+\s+R", found.group(1))]
                   if found else [ref(body, b"Contents")])
        return b"\n".join(self.stream(n) for n in numbers if n is not None)

    def page_fonts(self, page_number):
        resources = self.dictionary(self.body(page_number), b"Resources")
        fonts = self.dictionary(resources, b"Font")
        return {name: int(number) for name, number in
                re.findall(rb"/([^\s/<>\[\]()]+)\s*(\d+)\s+\d+\s+R", fonts)}


def ref(body, key):
    found = re.search(rb"/" + key + rb"\s*(\d+)\s+\d+\s+R", body)
    return int(found.group(1)) if found else None


def balanced(body, start):
    depth = 0
    index = start
    while index < len(body):
        if body.startswith(b"<<", index):
            depth += 1
            index += 2
        elif body.startswith(b">>", index):
            depth -= 1
            index += 2
            if depth == 0:
                return body[start:index]
        else:
            index += 1
    raise ValueError("unbalanced dictionary")


def utf16(hex_digits):
    return bytes.fromhex(hex_digits).decode("utf-16-be", "replace")


def parse_cmap(text):
    widths = [len(low) // 2 for low, _ in re.findall(
        r"<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>",
        "".join(re.findall(r"begincodespacerange(.*?)endcodespacerange", text, re.S)))]
    mapping = {"width": max(widths) if widths else 1}
    for block in re.findall(r"beginbfchar(.*?)endbfchar", text, re.S):
        for source, target in re.findall(r"<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]*)>", block):
            mapping[int(source, 16)] = utf16(target)
    for block in re.findall(r"beginbfrange(.*?)endbfrange", text, re.S):
        for low, high, target in re.findall(
                r"<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>\s*(\[[^\]]*\]|<[0-9A-Fa-f]*>)", block):
            low, high = int(low, 16), int(high, 16)
            if target.startswith("["):
                for offset, item in enumerate(re.findall(r"<([0-9A-Fa-f]*)>", target)):
                    mapping[low + offset] = utf16(item)
            else:
                base = bytes.fromhex(target[1:-1])
                for offset in range(high - low + 1):
                    last = int.from_bytes(base[-2:], "big") + offset
                    mapping[low + offset] = (base[:-2] + last.to_bytes(2, "big")).decode("utf-16-be", "replace")
    return mapping


def decode(mapping, raw):
    if mapping is None:
        return raw.decode("latin-1")
    width = mapping["width"]
    return "".join(mapping.get(int.from_bytes(raw[i:i + width], "big"), "")
                   for i in range(0, len(raw) - width + 1, width))


def literal(content, start):
    out = bytearray()
    depth = 1
    index = start + 1
    escapes = {ord("n"): b"\n", ord("r"): b"\r", ord("t"): b"\t", ord("b"): b"\b", ord("f"): b"\f"}
    while index < len(content):
        byte = content[index]
        if byte == 0x5C:
            following = content[index + 1]
            if following in escapes:
                out += escapes[following]
                index += 2
            elif 0x30 <= following <= 0x37:
                digits = re.match(rb"[0-7]{1,3}", content[index + 1:index + 4]).group(0)
                out.append(int(digits, 8) & 0xFF)
                index += 1 + len(digits)
            elif following in (0x0A, 0x0D):
                index += 2
            else:
                out.append(following)
                index += 2
            continue
        if byte == 0x28:
            depth += 1
        elif byte == 0x29:
            depth -= 1
            if depth == 0:
                return bytes(out), index + 1
        out.append(byte)
        index += 1
    raise ValueError("unterminated string")


def tokens(content):
    index = 0
    end = len(content)
    while index < end:
        char = content[index:index + 1]
        if char in WHITESPACE:
            index += 1
        elif char == b"%":
            while index < end and content[index:index + 1] not in b"\r\n":
                index += 1
        elif char == b"(":
            value, index = literal(content, index)
            yield "string", value
        elif content.startswith(b"<<", index) or content.startswith(b">>", index):
            yield "operator", content[index:index + 2]
            index += 2
        elif char == b"<":
            close = content.index(b">", index)
            digits = re.sub(rb"\s", b"", content[index + 1:close])
            yield "string", bytes.fromhex((digits + b"0" * (len(digits) % 2)).decode("ascii"))
            index = close + 1
        elif char in b"[]":
            yield "operator", char
            index += 1
        elif char == b"/":
            stop = index + 1
            while stop < end and content[stop:stop + 1] not in DELIMITERS:
                stop += 1
            yield "name", content[index + 1:stop]
            index = stop
        else:
            stop = index + 1
            while stop < end and content[stop:stop + 1] not in DELIMITERS:
                stop += 1
            word = content[index:stop]
            index = stop
            try:
                yield "number", float(word)
            except ValueError:
                yield "operator", word
                if word == b"ID":
                    index = content.index(b"EI", index) + 2


def multiply(first, second):
    a, b, c, d, e, f = first
    g, h, i, j, k, m = second
    return (a * g + b * i, a * h + b * j, c * g + d * i, c * h + d * j,
            e * g + f * i + k, e * h + f * j + m)


IDENTITY = (1.0, 0.0, 0.0, 1.0, 0.0, 0.0)


def text_runs(source, page_number):
    fonts = source.page_fonts(page_number)
    runs = []
    stack = []
    ctm = IDENTITY
    line = IDENTITY
    leading = 0.0
    font = None
    size = 0.0
    operands = []
    arrays = []

    def show(parts):
        mapping = source.unicode_map(fonts[font]) if font in fonts else None
        text = "".join(decode(mapping, part) for part in parts if isinstance(part, bytes))
        placed = multiply(line, ctm)
        if abs(placed[1]) > 1e-6 or abs(placed[2]) > 1e-6:
            return
        runs.append((placed[4], placed[5], size * abs(placed[3]), text))

    for kind, value in tokens(source.page_contents(page_number)):
        if kind != "operator":
            (arrays[-1] if arrays else operands).append(value)
            continue
        if value == b"[":
            arrays.append([])
            continue
        if value == b"]":
            finished = arrays.pop()
            (arrays[-1] if arrays else operands).append(finished)
            continue
        if value in (b"<<", b">>"):
            continue
        if value == b"q":
            stack.append(ctm)
        elif value == b"Q":
            ctm = stack.pop() if stack else IDENTITY
        elif value == b"cm" and len(operands) >= 6:
            ctm = multiply(tuple(operands[-6:]), ctm)
        elif value == b"BT":
            line = IDENTITY
        elif value == b"Tf" and len(operands) >= 2:
            font = operands[-2] if isinstance(operands[-2], bytes) else None
            size = operands[-1]
        elif value == b"TL" and operands:
            leading = operands[-1]
        elif value in (b"Td", b"TD") and len(operands) >= 2:
            if value == b"TD":
                leading = -operands[-1]
            line = multiply((1.0, 0.0, 0.0, 1.0, operands[-2], operands[-1]), line)
        elif value == b"Tm" and len(operands) >= 6:
            line = tuple(operands[-6:])
        elif value == b"T*":
            line = multiply((1.0, 0.0, 0.0, 1.0, 0.0, -leading), line)
        elif value == b"TJ" and operands and isinstance(operands[-1], list):
            show(operands[-1])
        elif value == b"Tj" and operands:
            show([operands[-1]])
        elif value in (b"'", b'"') and operands:
            line = multiply((1.0, 0.0, 0.0, 1.0, 0.0, -leading), line)
            show([operands[-1]])
        operands = []
    return runs


def body_lines(runs):
    rows = {}
    for x, y, size, text in runs:
        rows.setdefault(round(y, 1), []).append((x, size, text))
    lines = []
    for y, row in rows.items():
        row.sort()
        left = row[0][0]
        if not BODY_LEFT[0] <= left <= BODY_LEFT[1]:
            continue
        if not all(BODY_SIZE[0] <= size <= BODY_SIZE[1] for _, size, _ in row):
            continue
        last_x, _, last_text = row[-1]
        if last_text.strip() or len(row) < 2:
            continue
        text = " ".join("".join(text for _, _, text in row).split())
        if len(text) < MIN_LINE_CHARACTERS:
            continue
        size = row[0][1]
        lines.append({"y": y, "rect": [round(left, 2), round(y - DESCENT * size, 2),
                                       round(last_x, 2), round(y + ASCENT * size, 2)],
                      "text": text})
    lines.sort(key=lambda item: -item["y"])
    return lines


def runs_of(lines, count):
    starts = []
    for index in range(len(lines) - count + 1):
        chunk = lines[index:index + count]
        if all(LINE_PITCH[0] <= chunk[i]["y"] - chunk[i + 1]["y"] <= LINE_PITCH[1]
               for i in range(count - 1)):
            starts.append(index)
    return starts


def pick(seed, count):
    return int.from_bytes(hashlib.sha256(seed.encode("ascii")).digest()[:4], "big") % count


def date(index):
    minutes = index * 97
    day, rest = divmod(minutes, 24 * 60)
    return f"D:202404{1 + day % 28:02d}{rest // 60:02d}{rest % 60:02d}00"


def note_appearance(rect, argb):
    left, bottom = rect[0], rect[1]
    size = min(rect[2] - rect[0], rect[3] - rect[1])
    right, top = left + size, bottom + size
    inset, fold = size * 0.08, size * 0.3
    fill = _rgb(argb)
    edge = [channel * 0.55 for channel in fill]
    shade = [channel * 0.8 for channel in fill]

    def point(x, y, operator):
        return f"{x:.3f} {y:.3f} {operator}\n"

    def colour(values, operator):
        return f"{values[0]:.3f} {values[1]:.3f} {values[2]:.3f} {operator}\n"

    stream = "q\n1 j\n1 J\n" + f"{size * 0.06:.3f} w\n" + colour(fill, "rg") + colour(edge, "RG")
    stream += point(left + inset, top - inset, "m") + point(right - inset, top - inset, "l")
    stream += point(right - inset, bottom + inset + fold, "l")
    stream += point(right - inset - fold, bottom + inset, "l") + point(left + inset, bottom + inset, "l")
    stream += "b\n" + colour(shade, "rg")
    stream += point(right - inset, bottom + inset + fold, "m")
    stream += point(right - inset - fold, bottom + inset + fold, "l")
    stream += point(right - inset - fold, bottom + inset, "l") + "b\n" + f"{size * 0.05:.3f} w\n"
    line_left = left + inset + size * 0.14
    line_right = right - inset - size * 0.14
    for i in range(3):
        y = top - inset - size * (0.22 + 0.17 * i)
        end = line_left + (line_right - line_left) * 0.45 if i == 2 else line_right
        stream += point(line_left, y, "m") + point(end, y, "l") + "S\n"
    return (stream + "Q\n").encode("ascii")


def plan(source):
    pages = source.pages()
    lines_by_page = [body_lines(text_runs(source, number)) for number in pages]
    eligible = [index for index, lines in enumerate(lines_by_page) if len(lines) >= 4]
    if len(eligible) < HIGHLIGHT_GROUPS + STICKY_NOTES:
        raise ValueError(f"only {len(eligible)} pages carry enough body text")
    used = set()
    groups = []
    for group in range(HIGHLIGHT_GROUPS):
        count = 3 if group % 10 == 3 else 2 if group % 5 == 1 else 1
        position = group * len(eligible) // HIGHLIGHT_GROUPS
        while True:
            page = eligible[position % len(eligible)]
            starts = runs_of(lines_by_page[page], count)
            if page not in used and starts:
                break
            position += 1
        used.add(page)
        start = starts[pick(f"group-{group}", len(starts))]
        colour = COLOURS[pick(f"colour-{group}", len(COLOURS))]
        groups.append({
            "key": f"perf-{group:03d}",
            "page": page,
            "lines": lines_by_page[page][start:start + count],
            "colour": colour,
            "underline": group % UNDERLINE_EVERY == UNDERLINE_EVERY - 1,
            "note": (f"Note {group // NOTED_EVERY + 1} on highlight {group + 1}: compare this "
                     f"passage with the exercise at the end of the chapter.")
            if group % NOTED_EVERY == 0 else None,
            "created": date(group),
        })
    notes = []
    for note in range(STICKY_NOTES):
        page = eligible[(note * len(eligible) // STICKY_NOTES + len(eligible) // (2 * STICKY_NOTES))
                        % len(eligible)]
        anchor = lines_by_page[page][pick(f"note-{note}", len(lines_by_page[page]))]
        bottom = round(anchor["y"] - NOTE_SIDE / 2 + 4, 2)
        notes.append({
            "key": f"perf-note-{note:02d}",
            "page": page,
            "rect": [NOTE_LEFT, bottom, NOTE_LEFT + NOTE_SIDE, round(bottom + NOTE_SIDE, 2)],
            "colour": COLOURS[note % len(COLOURS)],
            "text": f"Sticky note {note + 1}: revisit page {page + 1} before the next session.",
            "created": date(HIGHLIGHT_GROUPS + note),
        })
    return pages, groups, notes


def highlight_annotation(group, line, index):
    argb = PALETTE[group["colour"]]
    ink = _underline_ink(argb) if group["underline"] else argb
    left, bottom, right, top = line["rect"]
    annotation = {
        "Type": Name("Annot"),
        "Subtype": Name("Underline" if group["underline"] else "Highlight"),
        "Rect": [left, bottom, right, top],
        "C": [round(channel, 4) for channel in _rgb(ink)],
        "QuadPoints": [left, top, right, top, left, bottom, right, bottom],
        "F": 4,
        "MJQuote": _pdf_text("\n".join(item["text"] for item in group["lines"])),
        "T": MJ_TITLE,
        "NM": f"{group['key']}-{index}",
        "MJGroup": group["key"],
        "MJColor": _hex6(argb),
        "CreationDate": group["created"],
        "M": group["created"],
    }
    if group["note"]:
        annotation["Contents"] = _pdf_text(group["note"])
    return annotation


def note_annotation(note, appearance):
    argb = PALETTE[note["colour"]]
    return {
        "Type": Name("Annot"),
        "Subtype": Name("Text"),
        "Rect": note["rect"],
        "C": [round(channel, 4) for channel in _rgb(argb)],
        "F": 4,
        "Contents": _pdf_text(note["text"]),
        "NM": note["key"],
        "MJGroup": note["key"],
        "MJColor": _hex6(argb),
        "CreationDate": note["created"],
        "M": note["created"],
        "AP": {"N": appearance},
    }


def with_annotations(source, page_number, refs):
    body = source.body(page_number)
    added = b" ".join(_serialise(item) for item in refs)
    inline = re.search(rb"/Annots\s*\[([^\]]*)\]", body)
    if inline:
        return body[:inline.end(1)] + b" " + added + body[inline.end(1):]
    indirect = ref(body, b"Annots")
    if indirect is not None:
        existing = source.body(indirect).strip()[1:-1]
        found = re.search(rb"/Annots\s*\d+\s+\d+\s+R", body)
        return body[:found.start()] + b"/Annots[" + existing + b" " + added + b"]" + body[found.end():]
    closing = body.rstrip().rindex(b">>")
    return body[:closing] + b"/Annots[" + added + b"]" + body[closing:]


def incremental_update(source, pages, groups, notes):
    writer = PdfWriter()
    next_number = source.size
    objects = []
    by_page = {}

    def add(item):
        nonlocal next_number
        number = next_number
        next_number += 1
        objects.append((number, item))
        return Ref(number)

    for group in groups:
        for index, line in enumerate(group["lines"]):
            by_page.setdefault(group["page"], []).append(add(highlight_annotation(group, line, index)))
    for note in notes:
        appearance = add(Stream(note_appearance(note["rect"], PALETTE[note["colour"]]), {
            "Type": Name("XObject"), "Subtype": Name("Form"), "BBox": note["rect"]}, compress=False))
        by_page.setdefault(note["page"], []).append(add(note_annotation(note, appearance)))
    for page, refs in sorted(by_page.items()):
        objects.append((pages[page], Raw(with_annotations(source, pages[page], refs).decode("latin-1"))))

    out = bytearray(source.data)
    if not out.endswith(b"\n"):
        out += b"\n"
    offsets = {}
    for number, item in sorted(objects, key=lambda entry: entry[0]):
        offsets[number] = len(out)
        out += f"{number} 0 obj\n".encode("ascii") + writer._body(item) + b"\nendobj\n"
    xref_at = len(out)
    out += b"xref\n"
    numbers = sorted(offsets)
    run_start = 0
    for position in range(1, len(numbers) + 1):
        if position == len(numbers) or numbers[position] != numbers[position - 1] + 1:
            chunk = numbers[run_start:position]
            out += f"{chunk[0]} {len(chunk)}\n".encode("ascii")
            for number in chunk:
                out += f"{offsets[number]:010d} 00000 n \n".encode("ascii")
            run_start = position
    first_id = re.search(rb"/ID\s*\[\s*<([0-9A-Fa-f]+)>", source.trailer).group(1).decode("ascii")
    digest = hashlib.md5(bytes(out[len(source.data):])).hexdigest().upper()
    trailer = {
        "Size": next_number,
        "Root": Ref(ref(source.trailer, b"Root")),
        "Info": Ref(ref(source.trailer, b"Info")),
        "ID": [Raw(f"<{first_id}>"), Raw(f"<{digest}>")],
        "Prev": source.startxref,
    }
    out += b"trailer\n" + _serialise(trailer) + f"\nstartxref\n{xref_at}\n%%EOF\n".encode("ascii")
    return bytes(out)


@fixture_group("perf_book", "The TLCL book with highlights, notes and sticky notes spread across it")
def build(root):
    source = SourcePdf(check_tlcl(open(os.path.join(ASSET_DIR, TLCL_NAME), "rb").read()))
    pages, groups, notes = plan(source)
    data = incremental_update(source, pages, groups, notes)
    path = out_path(root, FIXTURE)
    with open(path, "wb") as handle:
        handle.write(data)
    annotations = sum(len(group["lines"]) for group in groups)
    underlines = [group for group in groups if group["underline"]]
    noted = [group for group in groups if group["note"]]
    first = min(groups, key=lambda group: group["page"])
    manifest.register(
        FIXTURE, path,
        f"{TLCL_NAME} unchanged, plus one incremental update that adds {HIGHLIGHT_GROUPS} app owned "
        f"highlight groups over real body lines, {len(noted)} of them with a note, and "
        f"{STICKY_NOTES} app owned sticky notes in the right margin, spread across the whole book. "
        "The list timing fixture: a real book scans as slowly as a real library file",
        pages=len(pages),
        source=os.path.join("assets", TLCL_NAME),
        highlight_groups=len(groups),
        highlight_annotations=annotations,
        underline_groups=len(underlines),
        multi_line_groups=sum(1 for group in groups if len(group["lines"]) > 1),
        highlight_notes=len(noted),
        sticky_notes=len(notes),
        notes_list_entries=len(noted) + len(notes),
        colours=sorted({group["colour"] for group in groups}),
        pages_with_highlights=len({group["page"] for group in groups}),
        pages_with_sticky_notes=len({note["page"] for note in notes}),
        first_highlight_page_index=first["page"],
        first_highlight_group=first["key"],
        first_highlight_rect=first["lines"][0]["rect"],
        first_highlight_quote=first["lines"][0]["text"],
        last_highlight_page_index=max(group["page"] for group in groups),
        sticky_note_page_indexes=[note["page"] for note in notes],
        markers="T = MJ PDF, NM, MJGroup, MJQuote, MJColor, CreationDate, M; sticky notes carry "
                "NM, MJGroup, MJColor and the app's note appearance stream",
        construction="the committed bytes of the source, then new annotation objects, rewritten "
                     "page dictionaries and a cross reference section chained with /Prev",
        used_by="testing/runner/perf-compare.py list timings",
    ).tag("perf_memory")
