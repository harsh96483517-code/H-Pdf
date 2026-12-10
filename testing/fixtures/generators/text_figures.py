import os

from lib import manifest
from lib.doc import Document
from lib.pdfwriter import Name, PdfWriter, Stream
from lib.registry import out_path

BODY_SIZE = 11.0
LEADING = 15.0
MARGIN = 72.0
BODY_WIDTH = 468.0
TOP_LINE = 695.0
PARAGRAPH_GAP = 11.0
FIGURE_GAP = 24.0

RED = (220, 30, 30)
GREEN = (30, 160, 60)
BLUE = (40, 70, 210)
YELLOW = (240, 200, 20)
MAGENTA = (200, 40, 200)

SENTENCES = (
    "The harbour master kept a camera in the watch room and photographed every ship that came in past the mole.",
    "Most of the plates were lost in the flood of that spring, but a few survived in a tin box under the stairs.",
    "The surviving prints show the old crane, the coal sheds and the pilot boat tied up at the north steps.",
    "A visitor from the museum took the box away in the autumn and returned it with every print catalogued.",
    "The catalogue gives each print a number, a date and a line about the weather on the day it was taken.",
    "Several prints carry a second number in pencil on the back, which nobody has been able to explain.",
    "The pilots said the camera was a nuisance, because the harbour master stood on the steps to use it.",
    "He would not move for anybody while the shutter was open, not even for the mail boat in a rising wind.",
    "In the long summer evenings he printed the plates himself in a cupboard behind the chart room.",
    "The smell of the fixing bath reached the chart room, and the pilots complained about that as well.",
    "When he retired the camera went to his nephew, who used it once at a wedding and then sold it.",
    "The tin box stayed in the watch room for another forty years before anyone thought to open it.",
    "The museum now shows six of the prints in a glass case beside the model of the pilot boat.",
    "Visitors are most interested in the print of the crane, which was taken down the year after the flood.",
    "The harbour itself has changed less than the prints suggest, since the mole and the steps are still there.",
    "Only the sheds are gone, and the space where they stood is a car park for the ferry.",
)


def _sentences(start, count):
    return " ".join(SENTENCES[(start + k) % len(SENTENCES)] for k in range(count))


def _photo(width, height, seed):
    data = bytearray()
    for y in range(height):
        for x in range(width):
            data += bytes((
                (x * 200 // width + seed * 37) % 256,
                (y * 200 // height + seed * 53) % 256,
                ((x // 12 + y // 12) % 2) * 60 + 120,
            ))
    return width, height, "DeviceRGB", bytes(data)


def _solid(width, height, rgb):
    return width, height, "DeviceRGB", bytes(rgb) * (width * height)


def _quadrants(width, height):
    data = bytearray()
    for y in range(height):
        for x in range(width):
            top = y < height // 2
            left = x < width // 2
            if top and left:
                data += bytes(RED)
            elif top:
                data += bytes(GREEN)
            elif left:
                data += bytes(BLUE)
            else:
                data += bytes(YELLOW)
    return width, height, "DeviceRGB", bytes(data)


def _scan(width, height):
    data = bytearray()
    for y in range(height):
        in_band = 30 <= y < height - 30 and (y - 30) % 18 < 7
        for x in range(width):
            if in_band and 30 <= x < width - 30 and (x // 23) % 6 != 5:
                data.append(60)
            else:
                data.append(236)
    return width, height, "DeviceGray", bytes(data)


class _FigurePages:
    def __init__(self, doc):
        self.doc = doc
        self.images = {}
        self.rotation = {}
        self.crop = {}

    def page(self, rotation=None, crop=None):
        page = self.doc.add_page()
        index = len(self.doc.pages) - 1
        self.images[index] = []
        if rotation is not None:
            self.rotation[index] = rotation
        if crop is not None:
            self.crop[index] = crop
        return page

    def place(self, page, image, x, y, width, height):
        index = self.doc.pages.index(page)
        name = f"Fig{len(self.images[index]) + 1}"
        self.images[index].append((name, image))
        page.ops.append(f"q {width:.2f} 0 0 {height:.2f} {x:.2f} {y:.2f} cm /{name} Do Q")
        return (round(x, 2), round(y, 2), round(x + width, 2), round(y + height, 2))

    def paragraph(self, page, text, top, x=MARGIN, width=BODY_WIDTH):
        lines = self.doc.wrap(text, "serif", BODY_SIZE, width)
        font = self.doc.font("serif")
        for line in lines:
            if font.text_width(line, BODY_SIZE) > width:
                raise AssertionError(f"line overflows {width:.0f}pt: {line!r}")
        y = top
        for line in lines:
            page.text(x, y, line, font="serif", size=BODY_SIZE)
            y -= LEADING
        return y + LEADING, " ".join(lines)

    def save(self, path):
        doc = self.doc
        w = PdfWriter()
        catalog_ref = w.reserve()
        pages_ref = w.reserve()
        page_refs = [w.reserve() for _ in doc.pages]
        font_objs = doc._font_objects(w)
        for index, (page, pref) in enumerate(zip(doc.pages, page_refs)):
            content = w.add(Stream("\n".join(page.ops).encode("latin-1")))
            resources = {"ProcSet": [Name("PDF"), Name("Text"), Name("ImageB"), Name("ImageC")]}
            if page.fonts_used:
                resources["Font"] = {r: font_objs[r] for r in sorted(page.fonts_used)}
            xobjects = {}
            for name, (iw, ih, space, data) in self.images[index]:
                xobjects[name] = w.add(Stream(data, {
                    "Type": Name("XObject"), "Subtype": Name("Image"),
                    "Width": iw, "Height": ih, "ColorSpace": Name(space), "BitsPerComponent": 8,
                }))
            if xobjects:
                resources["XObject"] = xobjects
            page_dict = {"Type": Name("Page"), "Parent": pages_ref,
                         "MediaBox": [0, 0, page.width, page.height]}
            if index in self.crop:
                page_dict["CropBox"] = list(self.crop[index])
            if index in self.rotation:
                page_dict["Rotate"] = self.rotation[index]
            page_dict["Resources"] = resources
            page_dict["Contents"] = content
            w.add(page_dict, pref)
        w.add({"Type": Name("Pages"), "Kids": page_refs, "Count": len(page_refs)}, pages_ref)
        w.add({"Type": Name("Catalog"), "Pages": pages_ref}, catalog_ref)
        info = {"Producer": doc.producer, "Creator": doc.creator,
                "CreationDate": doc.creation_date, "ModDate": doc.creation_date}
        if doc.title:
            info["Title"] = doc.title
        w.trailer_extra["Root"] = catalog_ref
        w.trailer_extra["Info"] = w.add(info)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "wb") as fh:
            fh.write(w.build())
        return path


def build_all(root):
    _between_paragraphs(root)
    _two_columns(root)
    _sliced(root)
    _tiny_decoration(root)
    _repeating_logo(root)
    _rotated(root)
    _crop_offset(root)
    _scan_page(root)
    _background(root)
    _heavy(root)
    _vectors(root)
    _turned(root, 90)
    _turned(root, 270)
    _tall_page(root)


def _figure_between(pages, page, first_text, second_text, image, width, height, x=None):
    bottom_a, first = pages.paragraph(page, first_text, TOP_LINE)
    top = bottom_a - FIGURE_GAP
    left = (page.width - width) / 2 if x is None else x
    rect = pages.place(page, image, left, top - height, width, height)
    _, second = pages.paragraph(page, second_text, top - height - FIGURE_GAP - BODY_SIZE)
    return first, second, rect


def _between_paragraphs(root):
    pages = _FigurePages(Document(title="Photograph Between Paragraphs"))
    page = pages.page()
    first, second, rect = _figure_between(pages, page, _sentences(0, 3), _sentences(3, 3), _photo(320, 200, 1), 400, 250)
    extra = pages.page()
    bottom, a = pages.paragraph(extra, _sentences(6, 2), TOP_LINE)
    _, b = pages.paragraph(extra, _sentences(8, 2), bottom - LEADING - PARAGRAPH_GAP)
    banner_page = pages.page()
    _, _, banner = _figure_between(
        pages, banner_page, _sentences(10, 2), _sentences(12, 2), _photo(312, 60, 6), BODY_WIDTH, 90, x=MARGIN,
    )
    path = out_path(root, "text-figure-between-paragraphs.pdf")
    pages.save(path)
    manifest.register(
        "text-figure-between-paragraphs.pdf", path,
        "3 pages. Page 1: a paragraph, a 400 by 250 pt photograph centred below it, a second paragraph. "
        "Page 2: two text paragraphs and no image. Page 3: a paragraph, a 468 by 90 pt banner photograph the "
        "width of the text, a paragraph",
        pages=3, figure_page_index=0, figure_rect=list(rect), figure_pixels=[320, 200],
        paragraph_before=first, paragraph_after=second, text_only_page_index=1, text_only_paragraphs=[a, b],
        banner_page_index=2, banner_rect=list(banner),
    ).tag("text_search", "text_figures")


def _two_columns(root):
    pages = _FigurePages(Document(title="Two Columns With A Figure"))
    page = pages.page()
    column = 216.0
    right_x = MARGIN + column + 36.0
    bottom, left_one = pages.paragraph(page, _sentences(0, 3), TOP_LINE, width=column)
    _, left_two = pages.paragraph(page, _sentences(3, 3), bottom - LEADING - PARAGRAPH_GAP, width=column)
    bottom, right_one = pages.paragraph(page, _sentences(6, 2), TOP_LINE, x=right_x, width=column)
    top = bottom - FIGURE_GAP
    rect = pages.place(page, _photo(216, 144, 2), right_x, top - 144, column, 144)
    _, right_two = pages.paragraph(page, _sentences(8, 2), top - 144 - FIGURE_GAP - BODY_SIZE, x=right_x, width=column)
    path = out_path(root, "text-figure-two-columns.pdf")
    pages.save(path)
    manifest.register(
        "text-figure-two-columns.pdf", path,
        "1 page in two 216 pt columns. The left column holds two paragraphs, the right column a paragraph, "
        "a 216 by 144 pt photograph and a paragraph. The content stream draws the left column first",
        pages=1, figure_rect=list(rect), left_paragraphs=[left_one, left_two],
        right_paragraph_before=right_one, right_paragraph_after=right_two,
    ).tag("text_search", "text_figures")


def _sliced(root):
    pages = _FigurePages(Document(title="Sliced Photograph"))
    page = pages.page()
    bottom_a, first = pages.paragraph(page, _sentences(1, 3), TOP_LINE)
    strips = 10
    width, height, space, data = _photo(320, 200, 3)
    rows = height // strips
    strip_height = 24.0
    top = bottom_a - FIGURE_GAP
    rects = []
    for index in range(strips):
        chunk = data[index * rows * width * 3:(index + 1) * rows * width * 3]
        y = top - (index + 1) * strip_height
        rects.append(pages.place(page, (width, rows, space, chunk), 106, y, 400, strip_height))
    _, second = pages.paragraph(page, _sentences(4, 3), top - strips * strip_height - FIGURE_GAP - BODY_SIZE)
    path = out_path(root, "text-figure-sliced.pdf")
    pages.save(path)
    manifest.register(
        "text-figure-sliced.pdf", path,
        "1 page: a paragraph, one photograph cut into 10 image objects of 400 by 24 pt stacked edge to edge, "
        "and a paragraph. The slices touch, so they merge into one figure of 400 by 240 pt",
        pages=1, slices=strips, slice_rects=[list(r) for r in rects],
        merged_rect=[rects[-1][0], rects[-1][1], rects[0][2], rects[0][3]],
        paragraph_before=first, paragraph_after=second,
    ).tag("text_search", "text_figures")


def _tiny_decoration(root):
    pages = _FigurePages(Document(title="Tiny Decorations"))
    page = pages.page()
    ornaments = [pages.place(page, _solid(8, 8, RED), MARGIN - 22, TOP_LINE - 3, 14, 14)]
    bottom, first = pages.paragraph(page, _sentences(2, 3), TOP_LINE)
    divider_top = bottom - 14
    ornaments.append(pages.place(page, _solid(60, 3, BLUE), 246, divider_top - 6, 120, 6))
    bottom, second = pages.paragraph(page, _sentences(5, 3), divider_top - 6 - 20)
    ornaments.append(pages.place(page, _solid(10, 10, GREEN), 520, bottom - 40, 20, 20))
    path = out_path(root, "text-figure-tiny-decoration.pdf")
    pages.save(path)
    manifest.register(
        "text-figure-tiny-decoration.pdf", path,
        "1 page of two paragraphs with three small images: a 14 pt square before the first line, a 120 by 6 pt "
        "divider between the paragraphs and a 20 pt square below the text. Each is under 5% of the page in "
        "width or height, so none is a figure",
        pages=1, ornament_rects=[list(r) for r in ornaments], paragraphs=[first, second],
        min_side_points=[round(0.05 * page.width, 2), round(0.05 * page.height, 2)],
    ).tag("text_search", "text_figures")


def _repeating_logo(root):
    pages = _FigurePages(Document(title="Repeating Logo"))
    logo = _quadrants(60, 24)
    logo_rect = None
    photo_rect = None
    for index in range(6):
        page = pages.page()
        logo_rect = pages.place(page, logo, MARGIN, 712, 120, 48)
        if index == 2:
            _, _, photo_rect = _figure_between(
                pages, page, _sentences(index * 2, 2), _sentences(index * 2 + 2, 2), _photo(300, 180, 4), 300, 180,
            )
        else:
            bottom, _ = pages.paragraph(page, _sentences(index * 2, 2), TOP_LINE)
            pages.paragraph(page, _sentences(index * 2 + 2, 2), bottom - LEADING - PARAGRAPH_GAP)
    path = out_path(root, "text-figure-repeating-logo.pdf")
    pages.save(path)
    manifest.register(
        "text-figure-repeating-logo.pdf", path,
        "6 pages, each with the same 120 by 48 pt logo at the same place above the text. Page index 2 also "
        "carries a 300 by 180 pt photograph between its paragraphs",
        pages=6, logo_rect=list(logo_rect), photo_page_index=2, photo_rect=list(photo_rect),
    ).tag("text_search", "text_figures")


def _rotated(root):
    pages = _FigurePages(Document(title="Rotated Pages"))
    rects = []
    for index, rotation in enumerate((90, 270)):
        page = pages.page(rotation=rotation)
        _, _, rect = _figure_between(
            pages, page, _sentences(index * 3, 2), _sentences(index * 3 + 2, 2), _quadrants(200, 100), 300, 150,
        )
        rects.append(rect)
    path = out_path(root, "text-figure-rotated.pdf")
    pages.save(path)
    manifest.register(
        "text-figure-rotated.pdf", path,
        "2 portrait pages with /Rotate 90 and /Rotate 270, each a paragraph, a 300 by 150 pt image of four "
        "coloured quadrants (red top left, green top right, blue bottom left, yellow bottom right) and a "
        "paragraph. Shown upright the image is 150 wide and 300 tall, and its quadrants turn with the page",
        pages=2, rotations=[90, 270], figure_rects=[list(r) for r in rects],
        quadrants="red top left, green top right, blue bottom left, yellow bottom right",
        displayed_quadrants_rotate_90="blue top left, red top right, yellow bottom left, green bottom right",
        displayed_quadrants_rotate_270="green top left, yellow top right, red bottom left, blue bottom right",
    ).tag("text_search", "text_figures")


def _crop_offset(root):
    pages = _FigurePages(Document(title="Crop Box Offset"))
    crop = (100, 150, 560, 742)
    page = pages.page(crop=crop)
    decoy = pages.place(page, _solid(8, 8, MAGENTA), 10, 20, 80, 120)
    left = 130.0
    width = 400.0
    bottom, first = pages.paragraph(page, _sentences(4, 2), 700, x=left, width=width)
    top = bottom - FIGURE_GAP
    rect = pages.place(page, _quadrants(180, 120), 190, top - 160, 240, 160)
    _, second = pages.paragraph(page, _sentences(6, 2), top - 160 - FIGURE_GAP - BODY_SIZE, x=left, width=width)
    path = out_path(root, "text-figure-crop-offset.pdf")
    pages.save(path)
    manifest.register(
        "text-figure-crop-offset.pdf", path,
        "1 page whose crop box [100 150 560 742] does not start at 0,0. Inside it: a paragraph, a 240 by 160 pt "
        "image of four coloured quadrants and a paragraph. A magenta image outside the crop box must not show",
        pages=1, crop_box=list(crop), figure_rect=list(rect), outside_rect=list(decoy),
        quadrants="red top left, green top right, blue bottom left, yellow bottom right",
        paragraph_before=first, paragraph_after=second,
    ).tag("text_search", "text_figures")


def _scan_page(root):
    pages = _FigurePages(Document(title="Scanned Page"))
    page = pages.page()
    rect = pages.place(page, _scan(306, 396), 0, 0, page.width, page.height)
    path = out_path(root, "text-figure-scan.pdf")
    pages.save(path)
    manifest.register(
        "text-figure-scan.pdf", path,
        "1 page that is one full page grey image of text like bars and no text layer, like a scan",
        pages=1, extractable_characters=0, figure_rect=list(rect), image_pixels=[306, 396],
    ).tag("text_search", "text_figures")


def _background(root):
    pages = _FigurePages(Document(title="Background Image"))
    page = pages.page()
    background = pages.place(page, _solid(16, 16, (250, 244, 220)), 0, 0, page.width, page.height)
    first, second, rect = _figure_between(pages, page, _sentences(9, 3), _sentences(12, 3), _photo(300, 180, 5), 300, 180)
    path = out_path(root, "text-figure-background.pdf")
    pages.save(path)
    manifest.register(
        "text-figure-background.pdf", path,
        "1 page with a full page cream image drawn first, under two paragraphs and a 300 by 180 pt photograph "
        "between them. The background covers the page that has text, so only the photograph is a figure",
        pages=1, background_rect=list(background), figure_rect=list(rect),
        paragraph_before=first, paragraph_after=second,
    ).tag("text_search", "text_figures")


def _heavy(root):
    pages = _FigurePages(Document(title="Image Heavy Document"))
    count = 60
    rects = []
    for index in range(count):
        page = pages.page()
        width = 360 + (index % 5) * 20
        height = 220 + (index % 7) * 10
        _, _, rect = _figure_between(
            pages, page, _sentences(index, 2), _sentences(index + 5, 2), _photo(240, 160, index + 10), width, height,
        )
        rects.append(rect)
    distinct = len({tuple(round(v) for v in r) for r in rects})
    if distinct < 35:
        raise AssertionError(f"only {distinct} distinct figure rectangles, the repeating filter would hide them")
    path = out_path(root, "text-figure-heavy-60.pdf")
    pages.save(path)
    manifest.register(
        "text-figure-heavy-60.pdf", path,
        f"{count} pages, each a paragraph, a photograph of its own and a paragraph. The photograph sizes cycle "
        "through 5 widths and 7 heights, so no rectangle repeats on more than 2 pages",
        pages=count, figures_per_page=1, distinct_rectangles=distinct,
        figure_sizes_points="width 360 + (index mod 5) x 20, height 220 + (index mod 7) x 10",
    ).tag("text_search", "text_figures")


CHART_CAPTION = "Figure 1. Ships entering the harbour in each decade, 1900 to 1950."
CHART_YEARS = ("1900", "1910", "1920", "1930", "1940", "1950")
CHART_TICKS = ("0", "50", "100", "150")
CHART_BARS = (60, 95, 120, 80, 140, 110)
TABLE_ROWS = (
    ("Ship", "Tonnage", "Year"),
    ("Mary Rose", "120 tons", "1903"),
    ("Northern Star", "340 tons", "1911"),
    ("Pilot Seven", "45 tons", "1924"),
)


def _centered(page, doc, text, center_x, y, size):
    width = doc.font("sans").text_width(text, size)
    page.text(center_x - width / 2, y, text, font="sans", size=size)


def _vectors(root):
    doc = Document(title="Vector Figures")
    pages = _FigurePages(doc)

    chart_page = pages.page()
    bottom, chart_before = pages.paragraph(chart_page, _sentences(0, 2), TOP_LINE)
    top = bottom - FIGURE_GAP
    left, right = 156.0, 456.0
    height = 200.0
    base = top - height
    chart_page.rect(left, base, right - left, height, rgb=(0.6, 0.6, 0.6), fill=False)
    axis_x = left + 34
    axis_y = base + 24
    chart_page.line(axis_x, axis_y, axis_x, top - 10, width=1.0)
    chart_page.line(axis_x, axis_y, right - 10, axis_y, width=1.0)
    for index, tick in enumerate(CHART_TICKS):
        y = axis_y + index * 50
        chart_page.line(axis_x - 4, y, axis_x, y, width=0.8)
        tick_width = doc.font("sans").text_width(tick, 8)
        chart_page.text(axis_x - 7 - tick_width, y - 3, tick, font="sans", size=8)
    bar_width = 30.0
    gap = 14.0
    for index, (year, value) in enumerate(zip(CHART_YEARS, CHART_BARS)):
        x = axis_x + 12 + index * (bar_width + gap)
        chart_page.rect(x, axis_y, bar_width, value, rgb=(0.16, 0.27, 0.62), fill=True)
        _centered(chart_page, doc, year, x + bar_width / 2, axis_y - 14, 8)
    caption_y = base - 16
    _centered(chart_page, doc, CHART_CAPTION, (left + right) / 2, caption_y, 10)
    _, chart_after = pages.paragraph(chart_page, _sentences(2, 2), caption_y - FIGURE_GAP - BODY_SIZE)

    table_page = pages.page()
    bottom, table_before = pages.paragraph(table_page, _sentences(4, 2), TOP_LINE)
    column = 156.0
    row_height = 22.0
    table_top = bottom - FIGURE_GAP
    rows = len(TABLE_ROWS)
    for row in range(rows + 1):
        y = table_top - row * row_height
        table_page.line(MARGIN, y, MARGIN + 3 * column, y, width=0.8)
    for col in range(4):
        x = MARGIN + col * column
        table_page.line(x, table_top, x, table_top - rows * row_height, width=0.8)
    for row, cells in enumerate(TABLE_ROWS):
        for col, cell in enumerate(cells):
            font = "sans-bold" if row == 0 else "sans"
            table_page.text(MARGIN + col * column + 6, table_top - row * row_height - 15, cell, font=font, size=10)
    _, table_after = pages.paragraph(table_page, _sentences(6, 2), table_top - rows * row_height - FIGURE_GAP - BODY_SIZE)

    boxed_page = pages.page()
    bottom, boxed_before = pages.paragraph(boxed_page, _sentences(8, 2), TOP_LINE)
    box_top = bottom - FIGURE_GAP
    inner = BODY_WIDTH - 40
    lines = doc.wrap(_sentences(10, 3), "serif", BODY_SIZE, inner)
    band = 14.0
    box_height = len(lines) * LEADING + 20 + band
    boxed_page.rect(MARGIN, box_top - box_height, BODY_WIDTH, box_height, rgb=(0.95, 0.93, 0.86), fill=True)
    boxed_page.rect(MARGIN, box_top - band, BODY_WIDTH, band, rgb=(0.55, 0.42, 0.2), fill=True)
    boxed_page.rect(MARGIN + 6, box_top - band - 16, 10, 10, rgb=(0.55, 0.42, 0.2), fill=True)
    boxed_page.rect(MARGIN + BODY_WIDTH - 16, box_top - box_height + 6, 10, 10, rgb=(0.55, 0.42, 0.2), fill=True)
    boxed_page.rect(MARGIN + BODY_WIDTH - 16, box_top - band - 16, 10, 10, rgb=(0.55, 0.42, 0.2), fill=True)
    boxed_page.rect(MARGIN + 6, box_top - box_height + 6, 10, 10, rgb=(0.55, 0.42, 0.2), fill=True)
    boxed_page.rect(MARGIN, box_top - box_height, BODY_WIDTH, box_height, rgb=(0.3, 0.3, 0.3), fill=False)
    _, boxed_text = pages.paragraph(
        boxed_page, _sentences(10, 3), box_top - band - 10 - BODY_SIZE, x=MARGIN + 20, width=inner,
    )
    _, boxed_after = pages.paragraph(boxed_page, _sentences(13, 2), box_top - box_height - FIGURE_GAP - BODY_SIZE)

    path = out_path(root, "text-figure-vectors.pdf")
    pages.save(path)
    manifest.register(
        "text-figure-vectors.pdf", path,
        "3 pages of vector drawing, no images. Page 1: a paragraph, a framed bar chart of six bars with year labels "
        "under the bars and tick labels beside the axis, a one line caption, a paragraph. Page 2: a paragraph, a "
        "ruled table of 4 rows and 3 columns with text cells, a paragraph. Page 3: a paragraph, a boxed paragraph "
        "of prose on a tinted panel with a title band and four small square ornaments, a paragraph",
        pages=3, chart_rect=[left, base, right, top], chart_caption=CHART_CAPTION,
        chart_axis_labels=list(CHART_YEARS) + list(CHART_TICKS),
        chart_paragraph_before=chart_before, chart_paragraph_after=chart_after,
        table_rows=[list(r) for r in TABLE_ROWS], table_paragraph_before=table_before,
        table_paragraph_after=table_after, boxed_paragraph=boxed_text,
        boxed_paragraph_before=boxed_before, boxed_paragraph_after=boxed_after,
    ).tag("text_search", "text_figures")


TURNED_HEADER = "The Harbour Gazette"
TURNED_PAGES = 4
TURNED_HEADINGS = ("The Camera", "The Flood", "The Museum", "The Ferry")


class _TurnedPage:
    def __init__(self, pages, rotation):
        self.pages = pages
        self.rotation = rotation
        self.page = pages.page(rotation=rotation)
        self.user_width = self.page.width
        self.user_height = self.page.height
        self.width = self.user_height
        self.height = self.user_width

    def _user(self, display_x, display_y):
        if self.rotation == 90:
            return display_y, display_x
        return self.user_width - display_y, self.user_height - display_x

    def _turn(self):
        return (0, 1, -1, 0) if self.rotation == 90 else (0, -1, 1, 0)

    def text(self, display_x, baseline, line, font="serif", size=BODY_SIZE):
        f = self.pages.doc.font(font)
        self.page.fonts_used.add(f.resource)
        a, b, c, d = self._turn()
        x, y = self._user(display_x, baseline)
        self.page.ops.append(
            f"BT /{f.resource} {size:.2f} Tf 0.000 0.000 0.000 rg "
            f"{a} {b} {c} {d} {x:.2f} {y:.2f} Tm <{f.encode(line).hex()}> Tj ET"
        )

    def paragraph(self, text, first_baseline, size=BODY_SIZE):
        lines = self.pages.doc.wrap(text, "serif", size, self.width - 2 * MARGIN)
        baseline = first_baseline
        for line in lines:
            self.text(MARGIN, baseline, line, size=size)
            baseline += LEADING
        return baseline - LEADING, " ".join(lines)

    def image(self, image, display_x, display_top, width, height):
        index = self.pages.doc.pages.index(self.page)
        name = f"Fig{len(self.pages.images[index]) + 1}"
        self.pages.images[index].append((name, image))
        x, y = self._user(display_x, display_top + height)
        if self.rotation == 90:
            matrix = f"0 {width:.2f} {-height:.2f} 0 {x:.2f} {y:.2f}"
        else:
            matrix = f"0 {-width:.2f} {height:.2f} 0 {x:.2f} {y:.2f}"
        self.page.ops.append(f"q {matrix} cm /{name} Do Q")
        corners = [self._user(display_x, display_top), self._user(display_x + width, display_top + height)]
        xs = sorted(c[0] for c in corners)
        ys = sorted(c[1] for c in corners)
        return [round(xs[0], 2), round(ys[0], 2), round(xs[1], 2), round(ys[1], 2)]


def _turned(root, rotation):
    pages = _FigurePages(Document(title=f"Turned Text {rotation}"))
    font = pages.doc.font("serif")
    paragraphs = []
    figure = None
    for index in range(TURNED_PAGES):
        turned = _TurnedPage(pages, rotation)
        header_width = font.text_width(TURNED_HEADER, 9)
        turned.text((turned.width - header_width) / 2, 40, TURNED_HEADER, size=9)
        turned.text(MARGIN, 100, TURNED_HEADINGS[index], size=18)
        last, first = turned.paragraph(_sentences(index * 3, 2), 130)
        top = last + FIGURE_GAP
        if index == 0:
            width, height = 240.0, 150.0
            figure = turned.image(_quadrants(160, 100), (turned.width - width) / 2, top, width, height)
            top += height + FIGURE_GAP
        _, second = turned.paragraph(_sentences(index * 3 + 2, 2), top + BODY_SIZE)
        paragraphs.append([first, second])
    name = f"text-figure-turned-{rotation}.pdf"
    path = out_path(root, name)
    pages.save(path)
    manifest.register(
        name, path,
        f"{TURNED_PAGES} portrait pages with /Rotate {rotation} whose text and image are drawn turned in user space, "
        "so the reader shows them upright on a landscape page. Each page: the running header "
        f"{TURNED_HEADER!r} at 9 pt, a heading at 18 pt, two paragraphs. Page 1 also holds a 240 by 150 pt "
        "image of four coloured quadrants, upright as shown, between its paragraphs",
        pages=TURNED_PAGES, rotation=rotation, header=TURNED_HEADER, headings=list(TURNED_HEADINGS),
        paragraphs=paragraphs, figure_user_rect=figure, figure_displayed_points=[240, 150],
        quadrants_as_shown="red top left, green top right, blue bottom left, yellow bottom right",
    ).tag("text_search", "text_figures")


TALL_PAGE_HEIGHT = 2200.0
TALL_COLUMNS = 3
TALL_ROWS = 4
TALL_FIGURE_WIDTH = 140.0
TALL_FIGURE_HEIGHT = 320.0


def _tall_page(root):
    doc = Document(title="Tall Page Of Figures", page_size=(612.0, TALL_PAGE_HEIGHT))
    pages = _FigurePages(doc)
    page = pages.page()
    top_line = TALL_PAGE_HEIGHT - 72
    bottom, first = pages.paragraph(page, _sentences(0, 2), top_line)
    gap_x = (BODY_WIDTH - TALL_COLUMNS * TALL_FIGURE_WIDTH) / (TALL_COLUMNS - 1)
    top = bottom - FIGURE_GAP
    rects = []
    for row in range(TALL_ROWS):
        for col in range(TALL_COLUMNS):
            x = MARGIN + col * (TALL_FIGURE_WIDTH + gap_x)
            y = top - (row + 1) * TALL_FIGURE_HEIGHT - row * 20
            seed = 20 + row * TALL_COLUMNS + col
            rects.append(pages.place(page, _photo(90, 160, seed), x, y, TALL_FIGURE_WIDTH, TALL_FIGURE_HEIGHT))
    last_bottom = top - TALL_ROWS * TALL_FIGURE_HEIGHT - (TALL_ROWS - 1) * 20
    _, second = pages.paragraph(page, _sentences(2, 2), last_bottom - FIGURE_GAP - BODY_SIZE)
    path = out_path(root, "text-figure-tall-page.pdf")
    pages.save(path)
    manifest.register(
        "text-figure-tall-page.pdf", path,
        f"1 page of 612 by {TALL_PAGE_HEIGHT:.0f} pt: a paragraph, 12 photographs of 140 by 320 pt in 3 columns "
        "and 4 rows with 24 pt gaps, and a paragraph. Shown at twice their size and capped at 80% of a phone viewport, the 12 "
        "figures need more bytes than the 48 MB inline cache",
        pages=1, page_size=[612, TALL_PAGE_HEIGHT], figures=len(rects), figure_rects=[list(r) for r in rects],
        paragraph_before=first, paragraph_after=second,
    ).tag("text_search", "text_figures")
