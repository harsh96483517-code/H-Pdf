# Text mode evaluation

Ranks analyzer rule changes on real PDFs. Host PDFium differs from the app's build, the emulator stays the proof.

Needs a venv with pypdfium2 outside the repo, for example `python3 -m venv ../venv && ../venv/bin/pip install pypdfium2`.

1. Dump character metrics, one JSON per page, heading tags as ground truth, plus one `<pdf>__document.json`
   per PDF with its page count and outline (title, depth, page). Each page also gets `headingTagLevels`,
   `objectRegions` (left, bottom, right, top, kind per image or path object, as the app's native call),
   `objectRegionsTruncated` (walk hit its budget), `cropBox` (same coordinates), `pageRotation` (quarter turns)
   and `figureTags` (Figure elements):

       ../venv/bin/python -I tools/text-mode-eval/dump_metrics.py --corpus <pdfs> --out <dumps> --every 5 --pages 4

2. Write one outline per page with the analyzer, all three switches on. The runner builds each document's
   profile from the dumped pages and the outline, as the app does from its sampled pages, writes `profiles.tsv`
   next to the outlines, and marks bold as `**text**` and italic as `*text*`:

       ./gradlew :app:testDebugUnitTest --tests '*StructuredTextEvaluationRunner*' --rerun \
           -PtextModeEval.dumps=<dumps> -PtextModeEval.outlines=<outlines>

   Vector figures follow the app default; `-PtextModeEval.vectorFigures=false` turns them off. `vectors.tsv`
   lists every path cluster with its verdict, `removed.tsv` the text lines left out of the text.

3. Compare two outline runs: block counts, bold and italic runs, mono dominant pages, heading scores and the
   column signal when given the dumps:

       python3 -I tools/text-mode-eval/compare.py --before <baseline> --after <outlines> --dumps <dumps>

Write each run into a new outline folder. An empty outline file means the analyzer returned null for that page.
