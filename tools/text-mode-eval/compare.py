#!/usr/bin/env python3
from __future__ import annotations

import argparse
import json
import re
import unicodedata
from collections import defaultdict
from pathlib import Path

SHRINK_LINES = 3
HEADING_LINE = re.compile(r"^(#{1,6}) (.*)$", re.S)
FIGURE_LINE = re.compile(r"^!\[figure (\S+) (\S+) (\S+) (\S+)( vector)?\]$")
FIGURE_TAGS_KEY = "figureTags"
OBJECT_REGIONS_KEY = "objectRegions"
VALUES_PER_CHAR = 11
SEGMENT_MIN_CHARS = 12
COLUMN_MIN_SEGMENTS = 8
COLUMN_GROUP_SHARE = 0.25
COLUMN_GAP_SHARE = 0.15
COLUMN_RIGHT_START_SHARE = 0.35
INTERLEAVE_MIN_SWITCHES = 4
INTERLEAVE_SWITCH_SHARE = 0.3
COLUMN_PROSE_MEDIAN_CHARS = 30
BOLD_RUN = re.compile(r"\*\*(?=\S)(.+?)(?<=\S)\*\*")
ITALIC_RUN = re.compile(r"(?<!\*)\*(?=[^\s*])(.+?)(?<=[^\s*])\*(?!\*)")
PROFILES_FILE = "profiles.tsv"
HIDDEN_FILE = "hidden.tsv"


def parser() -> argparse.ArgumentParser:
    result = argparse.ArgumentParser(
        prog="tools/text-mode-eval/compare.py",
        description="Compare two folders of text mode outlines written by StructuredTextEvaluationRunner.",
    )
    result.add_argument("--before", type=Path, required=True, help="outline folder of the earlier run")
    result.add_argument("--after", type=Path, required=True, help="outline folder of the later run")
    result.add_argument("--dumps", type=Path, help="dump folder, enables heading scores and the column signal")
    result.add_argument("--list", type=int, default=30, help="pages listed per section")
    return result


def read_outlines(folder: Path) -> dict[str, str]:
    return {path.stem: path.read_text(encoding="utf-8") for path in sorted(folder.glob("*.txt"))}


def blocks(outline: str) -> list[tuple[str, int, str]]:
    result = []
    for chunk in outline.rstrip("\n").split("\n\n"):
        if not chunk:
            continue
        if chunk.startswith("```\n") and chunk.endswith("\n```"):
            result.append(("code", 0, chunk[4:-4]))
            continue
        if FIGURE_LINE.match(chunk):
            result.append(("figure", 0, chunk))
            continue
        match = HEADING_LINE.match(chunk)
        if match:
            result.append(("heading", len(match.group(1)), match.group(2)))
        else:
            result.append(("paragraph", 0, chunk))
    return result


def mark_counts(outline: str) -> tuple[int, int]:
    bold = italic = 0
    for kind, _, text in blocks(outline):
        if kind != "paragraph":
            continue
        bold += len(BOLD_RUN.findall(text))
        italic += len(ITALIC_RUN.findall(BOLD_RUN.sub(lambda match: match.group(1), text)))
    return bold, italic


def read_profiles(folder: Path) -> dict[str, dict[str, str]]:
    path = folder / PROFILES_FILE
    if not path.is_file():
        return {}
    rows = path.read_text(encoding="utf-8").splitlines()
    if not rows:
        return {}
    header = rows[0].split("\t")
    return {fields[0]: dict(zip(header, fields)) for fields in (row.split("\t") for row in rows[1:]) if fields}


def read_hidden(folder: Path) -> list[dict[str, str]] | None:
    path = folder / HIDDEN_FILE
    if not path.is_file():
        return None
    rows = path.read_text(encoding="utf-8").splitlines()
    if not rows:
        return []
    header = rows[0].split("\t")
    return [dict(zip(header, row.split("\t"))) for row in rows[1:] if row]


def hidden_summary(folder: Path, profiles: dict[str, dict[str, str]]) -> str:
    hidden = read_hidden(folder)
    if hidden is None:
        return "no hidden lines file"
    pages = {row["page"] for row in hidden}
    documents = {row["page"].split("__p")[0] for row in hidden}
    with_signatures = [row for row in profiles.values() if row.get("repeatingLines", "0") not in ("", "0")]
    signatures = sum(int(row["repeatingLines"]) for row in with_signatures)
    bands = defaultdict(int)
    for row in hidden:
        bands[row.get("band", "")] += 1
    return "%d lines on %d pages of %d documents (%d top, %d bottom); %d documents with %d signatures" % (
        len(hidden), len(pages), len(documents), bands["top"], bands["bottom"], len(with_signatures), signatures)


def line_count(outline: str) -> int:
    return sum(1 for line in outline.splitlines() if line.strip())


def normalize(text: str) -> str:
    return "".join(character for character in unicodedata.normalize("NFKC", text).casefold() if character.isalnum())


def load_dump(path: Path) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))


def heading_scores(outlines: dict[str, str], dumps: dict[str, dict], scored: set[str]) -> dict[str, float]:
    output = matched = matched_exact = truth = truth_numbered = 0
    for name in scored:
        found = [(level, normalize(text)) for kind, level, text in blocks(outlines.get(name, "")) if kind == "heading"]
        found = [item for item in found if item[1]]
        expected = [(item["level"], normalize(item["text"])) for item in dumps[name]["headings"]]
        expected = [item for item in expected if item[1]]
        output += len(found)
        truth += len(expected)
        truth_numbered += sum(1 for level, _ in expected if level > 0)
        unused = list(expected)
        for level, text in found:
            for index, (expected_level, expected_text) in enumerate(unused):
                if expected_text == text:
                    matched += 1
                    del unused[index]
                    break
        unused = list(expected)
        for level, text in found:
            for index, item in enumerate(unused):
                if item == (level, text):
                    matched_exact += 1
                    del unused[index]
                    break
    return {
        "output": output,
        "truth": truth,
        "precision": matched / output if output else 0.0,
        "recall": matched / truth if truth else 0.0,
        "precision_exact": matched_exact / output if output else 0.0,
        "recall_exact": matched_exact / truth_numbered if truth_numbered else 0.0,
    }


def figure_counts(outlines: dict[str, str]) -> dict[str, int]:
    return {name: count for name, count in (
        (name, sum(1 for kind, _, _ in blocks(outline) if kind == "figure")) for name, outline in outlines.items()) if count}


def figure_summary(label: str, outlines: dict[str, str]) -> str:
    counts = figure_counts(outlines)
    total = sum(counts.values())
    documents = {name.split("__p")[0] for name in counts}
    per_page = defaultdict(int)
    for count in counts.values():
        per_page[min(count, 5)] += 1
    spread = ", ".join("%s%s: %d" % (key, "+" if key == 5 else "", per_page[key]) for key in sorted(per_page))
    return "%s figures: %d on %d pages of %d documents (pages by figure count %s)" % (
        label, total, len(counts), len(documents), spread or "none")


def vector_figure_count(outlines: dict[str, str]) -> int:
    return sum(1 for outline in outlines.values() for kind, _, chunk in blocks(outline)
               if kind == "figure" and chunk.endswith(" vector]"))


def text_characters(outline: str) -> int:
    return sum(len(re.sub(r"\s|\*", "", text)) for kind, _, text in blocks(outline) if kind != "figure")


def text_loss_summary(before: dict[str, str], after: dict[str, str], listed: int) -> list[str]:
    losses = []
    for name in sorted(set(before) & set(after)):
        lost = text_characters(before[name]) - text_characters(after[name])
        if lost > 0:
            losses.append((lost, name))
    losses.sort(key=lambda item: (-item[0], item[1]))
    lines = ["text characters left out: %d on %d pages (after has %d vector figures)" % (
        sum(lost for lost, _ in losses), len(losses), vector_figure_count(after))]
    lines += ["  %s: %d characters" % (name, lost) for lost, name in losses[:listed]]
    return lines


def figure_tag_count(dump: dict) -> int | None:
    value = dump.get(FIGURE_TAGS_KEY)
    if value is None:
        return None
    return len(value) if isinstance(value, list) else int(value)


def segments(dump: dict) -> list[tuple[float, str]]:
    values = dump["values"]
    result: list[tuple[float, str]] = []
    start = None
    text: list[str] = []
    last_right = last_bottom = last_height = None

    def close() -> None:
        if start is not None:
            normalized = normalize("".join(text))
            if len(normalized) >= SEGMENT_MIN_CHARS:
                result.append((start, normalized))

    for base in range(0, len(values) - VALUES_PER_CHAR + 1, VALUES_PER_CHAR):
        left, bottom, right, top = values[base:base + 4]
        code = int(values[base + 6])
        if code in (0x0A, 0x0D):
            close()
            start, text, last_right = None, [], None
            continue
        if code <= 0x20 or right <= left or top <= bottom:
            if start is not None and code == 0x20:
                text.append(" ")
            continue
        height = top - bottom
        if last_right is not None and (
            abs(bottom - last_bottom) > 0.5 * max(height, last_height)
            or left < last_right - max(height, last_height)
            or left > last_right + 2 * max(height, last_height)
        ):
            close()
            start, text = None, []
        if start is None:
            start = left
        text.append(chr(code) if 0 < code < 0x110000 else "")
        last_right, last_bottom, last_height = right, bottom, height
    close()
    return result


def column_split(dump: dict, page_segments: list[tuple[float, str]]):
    if len(page_segments) < COLUMN_MIN_SEGMENTS:
        return None
    width = float(dump.get("pageWidth") or 0)
    if width <= 0:
        return None
    starts = sorted(start for start, _ in page_segments)
    best_gap = 0.0
    split = None
    for index in range(1, len(starts)):
        gap = starts[index] - starts[index - 1]
        if gap > best_gap:
            best_gap, split = gap, (starts[index - 1] + starts[index]) / 2
    if split is None or best_gap < COLUMN_GAP_SHARE * width or split < COLUMN_RIGHT_START_SHARE * width:
        return None
    left = sorted(len(text) for start, text in page_segments if start < split)
    right = sorted(len(text) for start, text in page_segments if start >= split)
    if min(len(left), len(right)) < COLUMN_GROUP_SHARE * len(starts):
        return None
    if min(left[len(left) // 2], right[len(right) // 2]) < COLUMN_PROSE_MEDIAN_CHARS:
        return None
    return split


def interleaved(outline: str, page_segments: list[tuple[float, str]], split: float) -> bool:
    text = normalize(outline)
    located = []
    for start, segment in page_segments:
        position = text.find(segment)
        if position >= 0:
            located.append((position, start >= split))
    if len(located) < COLUMN_MIN_SEGMENTS:
        return False
    located.sort()
    switches = sum(1 for index in range(1, len(located)) if located[index][1] != located[index - 1][1])
    return switches >= max(INTERLEAVE_MIN_SWITCHES, INTERLEAVE_SWITCH_SHARE * (len(located) - 1))


def main(argv: list[str] | None = None) -> int:
    options = parser().parse_args(argv)
    before = read_outlines(options.before)
    after = read_outlines(options.after)
    names = sorted(set(before) | set(after))
    changed = [name for name in names if before.get(name) != after.get(name)]
    shrank = []
    for name in names:
        lines_before = line_count(before.get(name, ""))
        lines_after = line_count(after.get(name, ""))
        if lines_before - lines_after > SHRINK_LINES:
            shrank.append((lines_before - lines_after, name, lines_before, lines_after))
    shrank.sort(reverse=True)

    print("pages: before %d, after %d, changed %d" % (len(before), len(after), len(changed)))
    print("pages without structured text: before %d, after %d" % (
        sum(1 for text in before.values() if not text), sum(1 for text in after.values() if not text)))
    for label, outlines in (("before", before), ("after", after)):
        kinds = defaultdict(int)
        for outline in outlines.values():
            for kind, _, _ in blocks(outline):
                kinds[kind] += 1
        print("%s: %d headings, %d code blocks, %d paragraphs" % (label, kinds["heading"], kinds["code"], kinds["paragraph"]))
    for label, folder, outlines in (("before", options.before, before), ("after", options.after, after)):
        bold = italic = 0
        for outline in outlines.values():
            counted = mark_counts(outline)
            bold += counted[0]
            italic += counted[1]
        profiles = read_profiles(folder)
        mono_documents = {name for name, row in profiles.items() if row.get("monoDominant") == "true"}
        mono_pages = sum(1 for name in outlines if name.split("__p")[0] in mono_documents)
        outline_documents = sum(1 for row in profiles.values() if row.get("outlineEntries", "0") not in ("", "0"))
        profile_note = "%d profiles, %d with outline entries" % (len(profiles), outline_documents) if profiles else "no profiles file"
        print("%s marks: %d bold runs, %d italic runs; mono dominant: %d documents, %d pages (%s)" % (
            label, bold, italic, len(mono_documents), mono_pages, profile_note))
        print("%s hidden headers and footers: %s" % (label, hidden_summary(folder, profiles)))
        print(figure_summary(label, outlines))
    for line in text_loss_summary(before, after, options.list):
        print(line)
    print("pages shorter by more than %d lines: %d" % (SHRINK_LINES, len(shrank)))
    for lost, name, lines_before, lines_after in shrank[:options.list]:
        print("  %s: %d to %d lines" % (name, lines_before, lines_after))

    if options.dumps is None:
        return 0
    dumps = {path.stem: load_dump(path) for path in sorted(options.dumps.glob("*.json")) if path.stem in set(names)}
    files_with_truth = {dump["file"] for dump in dumps.values() if dump["headings"]}
    scored = {name for name, dump in dumps.items() if dump["file"] in files_with_truth}
    truth_pages = sum(1 for name in scored if dumps[name]["headings"])
    untyped = sum(1 for name in scored for item in dumps[name]["headings"] if item["level"] == 0)
    print("heading ground truth: %d files, %d scored pages, %d pages with heading tags, %d untyped H tags" % (
        len(files_with_truth), len(scored), truth_pages, untyped))
    for label, outlines in (("before", before), ("after", after)):
        scores = heading_scores(outlines, dumps, scored)
        print("%s headings: %d found, %d tagged, precision %.3f recall %.3f, level exact precision %.3f recall %.3f" % (
            label, scores["output"], scores["truth"], scores["precision"], scores["recall"],
            scores["precision_exact"], scores["recall_exact"]))

    with_regions = {name for name, dump in dumps.items() if OBJECT_REGIONS_KEY in dump}
    tag_counts = {name: figure_tag_count(dump) for name, dump in dumps.items()}
    tagged_dumps = {name for name, count in tag_counts.items() if count is not None}
    tagged = {name for name in tagged_dumps if tag_counts[name]}
    print("figure ground truth: %d pages with object rectangles, %d dumps with the %s key, %d pages with Figure tags" % (
        len(with_regions), len(tagged_dumps), FIGURE_TAGS_KEY, len(tagged)))
    if tagged_dumps:
        tagged_files = {dumps[name]["file"] for name in tagged}
        scored_figures = {name for name in tagged_dumps if dumps[name]["file"] in tagged_files}
        for label, outlines in (("before", before), ("after", after)):
            counts = figure_counts(outlines)
            shown = {name for name in scored_figures if counts.get(name)}
            both = shown & tagged
            print("%s figure pages on %d pages of tagged files: %d with figures, %d with tags, %d both, "
                  "precision %.3f recall %.3f" % (
                      label, len(scored_figures), len(shown), len(tagged), len(both),
                      len(both) / len(shown) if shown else 0.0, len(both) / len(tagged) if tagged else 0.0))
            for name in sorted(shown ^ tagged)[:options.list]:
                print("  %s: %d figures, %d tags" % (name, counts.get(name, 0), tag_counts[name] or 0))

    candidates = {}
    for name, dump in dumps.items():
        page_segments = segments(dump)
        split = column_split(dump, page_segments)
        if split is not None:
            candidates[name] = (page_segments, split)
    print("two column candidates: %d pages" % len(candidates))
    for label, outlines in (("before", before), ("after", after)):
        flagged = sorted(name for name, (page_segments, split) in candidates.items()
                         if interleaved(outlines.get(name, ""), page_segments, split))
        print("%s interleaved columns: %d pages" % (label, len(flagged)))
        for name in flagged[:options.list]:
            print("  %s" % name)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
