package com.github.barteksc.pdfviewer;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.RectF;
import android.os.Build;
import android.view.MotionEvent;
import android.widget.Magnifier;

import com.github.barteksc.pdfviewer.util.TextDirectionUtil;
import com.shockwave.pdfium.PdfiumCore;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

final class TextSelectionManager {

    private static final int DEFAULT_SELECTION_COLOR = 0x663F51B5;
    private static final float HANDLE_OUTLINE_DP = 1.5f;
    private static final float HANDLE_SHADOW_RADIUS_DP = 2f;
    private static final float HANDLE_SHADOW_OFFSET_DP = 1f;
    private static final int HANDLE_SHADOW_COLOR = 0x47000000;
    private static final float OUTLINE_SHADE_AMOUNT = 0.6f;
    private static final int SELECTION_FILL_ALPHA = 0x66;
    private static final float WASHED_OUT_BRIGHTNESS_GAP = 0.2f;
    private static final int WASHED_OUT_FILL_ALPHA = 0x55;
    private static final float LINE_JOIN_GAP_FACTOR = 0.6f;
    private static final float INITIAL_HIT_TOLERANCE_DP = 8f;
    private static final float HANDLE_HIT_TOLERANCE_DP = 12f;
    private static final float SCALE_PROBE_PX = 100f;
    private static final float LINE_OVERLAP_THRESHOLD = 0.6f;
    private static final float LINE_MERGE_GAP_FACTOR = 0.5f;
    private static final float LOOSE_HEIGHT_LIMIT_FACTOR = 2.5f;
    private static final float FALLBACK_LINE_PAD_FACTOR = 0.15f;

    private enum Handle { NONE, START, END }

    private final PDFView pdfView;
    private final Paint selectionPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handleOutlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectUnion selectionShape = new RectUnion();
    private final Path runPath = new Path();
    private final Path handlePath = new Path();
    private final float[] boxScratch = new float[4];
    private final List<RectF> pdfRunRects = new ArrayList<>();
    private final List<RectF> selectionDocRects = new ArrayList<>();
    private final float handleTouchRadius;
    private final float minHandleRadius;
    private final float maxHandleRadius;
    private final float initialHitTolerancePx;
    private final float handleHitTolerancePx;

    private int selectionColor;
    private boolean enabled;
    private TextSelection selection;
    private int selectionCharCount;
    private boolean startHandleRtl;
    private boolean endHandleRtl;
    private int activePage = -1;
    private final PendingWordSelection pendingStart = new PendingWordSelection();
    private Handle dragging = Handle.NONE;
    private float dragOffsetX;
    private float dragOffsetY;
    private Object magnifier;
    private boolean magnifierCreated;

    TextSelectionManager(PDFView pdfView) {
        this.pdfView = pdfView;
        float density = pdfView.getResources().getDisplayMetrics().density;
        handleTouchRadius = 28f * density;
        minHandleRadius = 10f * density;
        maxHandleRadius = 20f * density;
        initialHitTolerancePx = INITIAL_HIT_TOLERANCE_DP * density;
        handleHitTolerancePx = HANDLE_HIT_TOLERANCE_DP * density;
        selectionPaint.setStyle(Paint.Style.FILL);
        handlePaint.setStyle(Paint.Style.FILL);
        handlePaint.setShadowLayer(
                HANDLE_SHADOW_RADIUS_DP * density, 0f, HANDLE_SHADOW_OFFSET_DP * density, HANDLE_SHADOW_COLOR);
        handleOutlinePaint.setStyle(Paint.Style.STROKE);
        handleOutlinePaint.setStrokeWidth(HANDLE_OUTLINE_DP * density);
        handleOutlinePaint.setStrokeJoin(Paint.Join.ROUND);
        setSelectionColor(DEFAULT_SELECTION_COLOR);
    }

    void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (!enabled) {
            clear();
        }
    }

    void setSelectionColor(int color) {
        int opaque = 0xFF000000 | (color & 0x00FFFFFF);
        selectionColor = opaque;
        handlePaint.setColor(opaque);
        handleOutlinePaint.setColor(outlineShade(opaque));
    }

    static void joinLineGaps(List<RectF> runs) {
        int upperStart = 0;
        int upperEnd = lineEnd(runs, upperStart);
        while (upperEnd < runs.size()) {
            int lowerEnd = lineEnd(runs, upperEnd);
            joinNeighboringLines(runs.subList(upperStart, upperEnd), runs.subList(upperEnd, lowerEnd));
            upperStart = upperEnd;
            upperEnd = lowerEnd;
        }
    }

    private static int lineEnd(List<RectF> runs, int start) {
        if (start >= runs.size()) {
            return start;
        }
        RectF first = runs.get(start);
        int end = start + 1;
        while (end < runs.size() && runs.get(end).top == first.top && runs.get(end).bottom == first.bottom) {
            end++;
        }
        return end;
    }

    private static void joinNeighboringLines(List<RectF> upperLine, List<RectF> lowerLine) {
        float upperBottom = upperLine.get(0).bottom;
        float lowerTop = lowerLine.get(0).top;
        float gap = lowerTop - upperBottom;
        float lineHeight = Math.min(upperBottom - upperLine.get(0).top, lowerLine.get(0).bottom - lowerTop);
        if (gap <= 0f || gap > lineHeight * LINE_JOIN_GAP_FACTOR) {
            return;
        }
        float middle = upperBottom + gap / 2f;
        for (RectF upper : upperLine) {
            for (RectF lower : lowerLine) {
                if (Math.min(upper.right, lower.right) > Math.max(upper.left, lower.left)) {
                    upper.bottom = middle;
                    lower.top = middle;
                }
            }
        }
    }

    static int selectionFill(int color, boolean darkPage) {
        float pageBrightness = darkPage ? 0f : 1f;
        if (Math.abs(brightness(color) - pageBrightness) < WASHED_OUT_BRIGHTNESS_GAP) {
            return (WASHED_OUT_FILL_ALPHA << 24) | (outlineShade(color) & 0x00FFFFFF);
        }
        return (SELECTION_FILL_ALPHA << 24) | (color & 0x00FFFFFF);
    }

    static int outlineShade(int color) {
        int red = (color >> 16) & 0xFF;
        int green = (color >> 8) & 0xFF;
        int blue = color & 0xFF;
        int target = brightness(color) > 0.5f ? 0 : 255;
        return 0xFF000000
                | (shadeChannel(red, target) << 16)
                | (shadeChannel(green, target) << 8)
                | shadeChannel(blue, target);
    }

    private static float brightness(int color) {
        int red = (color >> 16) & 0xFF;
        int green = (color >> 8) & 0xFF;
        int blue = color & 0xFF;
        return (0.299f * red + 0.587f * green + 0.114f * blue) / 255f;
    }

    private static int shadeChannel(int channel, int target) {
        return Math.round(channel + (target - channel) * OUTLINE_SHADE_AMOUNT);
    }

    boolean isEnabled() {
        return enabled;
    }

    boolean hasSelection() {
        return selection != null && !selection.isEmpty();
    }

    int[] selectionRange() {
        if (!hasSelection()) {
            return null;
        }
        return new int[] {selection.pageIndex, selection.baseChar, selection.extentChar};
    }

    boolean restoreSelection(int page, int baseChar, int extentChar) {
        PdfFile pdfFile = pdfView.pdfFile;
        if (!enabled || pdfFile == null || page < 0 || page >= pdfFile.getPagesCount() || baseChar == extentChar) {
            return false;
        }
        clear();
        if (!pdfFile.claimTextPage(page)) {
            pdfFile.ensureTextPage(page);
        }
        activePage = page;
        int charCount = pdfFile.pageCharCount(page);
        if (baseChar < 0 || extentChar < 0 || baseChar > charCount || extentChar > charCount) {
            clear();
            return false;
        }
        selection = new TextSelection();
        selection.pageIndex = page;
        selection.baseChar = baseChar;
        selection.extentChar = extentChar;
        rebuildRects();
        if (pdfRunRects.isEmpty()) {
            clear();
            return false;
        }
        notifyChanged();
        pdfView.invalidate();
        return hasSelection();
    }

    boolean isDraggingHandle() {
        return dragging != Handle.NONE;
    }

    boolean handleTouch(MotionEvent event) {
        if (!enabled || selection == null) {
            return false;
        }

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                return beginHandleDrag(event.getX(), event.getY());
            case MotionEvent.ACTION_MOVE:
                if (dragging != Handle.NONE) {
                    moveHandle(event.getX(), event.getY());
                    return true;
                }
                return false;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging != Handle.NONE) {
                    endHandleDrag();
                    return true;
                }
                return false;
            default:
                return dragging != Handle.NONE;
        }
    }

    boolean handleSingleTap(float viewX, float viewY) {
        if (selection == null) {
            if (pendingStart.isPending()) {
                pendingStart.cancel();
            }
            return false;
        }
        if (!containsSelectionPoint(viewX, viewY) && handleHitTest(viewX, viewY) == Handle.NONE) {
            clear();
        }
        return true;
    }

    boolean startWordSelectionAt(float viewX, float viewY) {
        PdfFile pdfFile = pdfView.pdfFile;
        if (!enabled || pdfFile == null) {
            return false;
        }

        float docX = -pdfView.getCurrentXOffset() + viewX;
        float docY = -pdfView.getCurrentYOffset() + viewY;
        int page = pdfFile.getPageAtOffset(pdfView.isSwipeVertical() ? docY : docX,
                pdfView.isSwipeVertical() ? docX : docY, pdfView.getZoom());
        if (page < 0 || page >= pdfFile.getPagesCount()) {
            return false;
        }

        clear();
        Boolean started = pdfFile.queryWithinMainThreadBudget(
                () -> startWordSelectionNow(pdfFile, page, docX, docY), null);
        if (started != null) {
            return publishStartedSelection(started);
        }
        int request = pendingStart.begin(page);
        prepareWordSelection(pdfFile, request, page, docX, docY, pdfView.getZoom());
        return true;
    }

    private void prepareWordSelection(PdfFile pdfFile, int request, int page, float docX, float docY, float zoom) {
        pdfFile.prepareTextPageLater(page, () -> {
            if (pdfView.pdfFile != pdfFile) {
                pendingStart.finish(request);
                return;
            }
            if (!pendingStart.isCurrent(request) || selection != null || pdfView.getZoom() != zoom) {
                abandonPreparedPage(pdfFile, request, page);
                return;
            }
            boolean[] engineFree = new boolean[1];
            Boolean retried = pdfFile.queryWithinMainThreadBudget(() -> {
                engineFree[0] = true;
                return startWordSelectionNow(pdfFile, page, docX, docY);
            }, null);
            if (retried != null) {
                pendingStart.finish(request);
                publishStartedSelection(retried);
            } else if (engineFree[0]) {
                abandonPreparedPage(pdfFile, request, page);
            } else {
                prepareWordSelection(pdfFile, request, page, docX, docY, zoom);
            }
        });
    }

    private void abandonPreparedPage(PdfFile pdfFile, int request, int page) {
        pendingStart.finish(request);
        if (!pdfFile.sharesDocumentPage(activePage, page)
                && !pdfFile.sharesDocumentPage(pendingStart.page(), page)) {
            pdfFile.closeTextPageLater(page);
        }
    }

    private boolean publishStartedSelection(boolean started) {
        if (started) {
            notifyChanged();
            pdfView.invalidate();
        }
        return started;
    }

    private Boolean startWordSelectionNow(PdfFile pdfFile, int page, float docX, float docY) {
        if (PdfFile.isMainThread() && !pdfFile.isTextPageReady(page)) {
            return null;
        }
        pdfFile.ensureTextPage(page);
        activePage = page;
        if (pdfFile.pageCharCount(page) <= 0) {
            clear();
            return false;
        }

        PointF point = pdfFile.documentToPdf(page, pdfView.getZoom(), docX, docY);
        float tolerance = viewDistanceToPdf(page, initialHitTolerancePx);
        int glyph = pdfFile.charIndexAtPagePoint(page, point.x, point.y, tolerance);
        if (glyph < 0) {
            clear();
            return false;
        }

        int[] word = expandWord(page, glyph);
        selection = new TextSelection();
        selection.pageIndex = page;
        selection.baseChar = word[0];
        selection.extentChar = word[1];
        rebuildRects();
        if (pdfRunRects.isEmpty()) {
            clear();
            return false;
        }
        return hasSelection();
    }

    String getSelectedText() {
        PdfFile pdfFile = pdfView.pdfFile;
        if (pdfFile == null || selection == null || selection.isEmpty()) {
            return "";
        }
        String raw = pdfFile.textRange(selection.pageIndex, selection.startChar(), selection.count());
        return normalizeCopiedText(raw);
    }

    PDFView.HighlightRequest getHighlightRequest() {
        if (selection == null || selection.isEmpty() || pdfRunRects.isEmpty()) {
            return null;
        }
        List<RectF> rects = new ArrayList<>(pdfRunRects.size());
        for (RectF pdfRect : pdfRunRects) {
            rects.add(new RectF(pdfRect));
        }
        return new PDFView.HighlightRequest(selection.pageIndex, rects, getSelectedText());
    }

    RectF getSelectionViewBounds() {
        if (selection == null || pdfRunRects.isEmpty() || pdfView.pdfFile == null) {
            return null;
        }

        RectF union = null;
        float zoom = pdfView.getZoom();
        for (RectF pdfRect : pdfRunRects) {
            RectF viewRect = selectionRectInView(pdfView.pdfFile, pdfRect, zoom);
            if (viewRect == null) {
                continue;
            }
            if (union == null) {
                union = viewRect;
            } else {
                union.union(viewRect);
            }
        }
        return union;
    }

    void appendDebugState(StringBuilder out) {
        PdfFile pdfFile = pdfView.pdfFile;
        if (pdfFile == null || selection == null || selection.isEmpty()) {
            return;
        }
        PDFView.debugPut(out, "selPage", selection.pageIndex);
        PDFView.debugPut(out, "selStart", selection.startChar());
        PDFView.debugPut(out, "selEnd", selection.endChar());
        PDFView.debugPut(out, "selCharCount", selectionCharCount);
        PDFView.debugPut(out, "selRects", debugRunRects(pdfFile));
        PDFView.debugPut(out, "selStartHandle", debugHandleCenter(Handle.START));
        PDFView.debugPut(out, "selEndHandle", debugHandleCenter(Handle.END));
        PDFView.debugPut(out, "selDragging", debugDraggingName());
    }

    private String debugRunRects(PdfFile pdfFile) {
        StringBuilder rects = new StringBuilder();
        float zoom = pdfView.getZoom();
        for (RectF pdfRect : pdfRunRects) {
            RectF viewRect = selectionRectInView(pdfFile, pdfRect, zoom);
            if (viewRect == null) {
                continue;
            }
            if (rects.length() > 0) {
                rects.append('|');
            }
            rects.append(PDFView.debugRect(viewRect));
        }
        return rects.toString();
    }

    private RectF selectionRectInView(PdfFile pdfFile, RectF pdfRect, float zoom) {
        RectF viewRect = pdfFile.pdfRectToDocument(
                selection.pageIndex,
                zoom,
                pdfRect.left,
                pdfRect.bottom,
                pdfRect.right,
                pdfRect.top
        );
        if (viewRect != null) {
            viewRect.offset(pdfView.getCurrentXOffset(), pdfView.getCurrentYOffset());
        }
        return viewRect;
    }

    private String debugHandleCenter(Handle handle) {
        PointF center = handleCenterView(handle);
        if (center == null) {
            return "";
        }
        return PDFView.debugFloat(center.x) + "," + PDFView.debugFloat(center.y);
    }

    private String debugDraggingName() {
        if (dragging == Handle.START) {
            return "start";
        }
        if (dragging == Handle.END) {
            return "end";
        }
        return "none";
    }

    void clear() {
        boolean hadSelection = selection != null;
        PdfFile pdfFile = pdfView.pdfFile;
        if (pdfFile != null && activePage >= 0) {
            pdfFile.closeTextPageLater(activePage);
        }
        pendingStart.cancel();
        activePage = -1;
        selection = null;
        dragging = Handle.NONE;
        pdfRunRects.clear();
        selectionCharCount = 0;
        startHandleRtl = false;
        endHandleRtl = false;
        dismissMagnifier();
        if (hadSelection) {
            pdfView.callbacks.callOnTextSelectionCleared();
        }
        pdfView.invalidate();
        pdfView.publishDebugState();
    }

    void recycle() {
        boolean hadSelection = selection != null;
        pendingStart.cancel();
        selection = null;
        activePage = -1;
        dragging = Handle.NONE;
        pdfRunRects.clear();
        selectionCharCount = 0;
        startHandleRtl = false;
        endHandleRtl = false;
        dismissMagnifier();
        if (hadSelection) {
            pdfView.callbacks.callOnTextSelectionCleared();
        }
    }

    void draw(Canvas canvas) {
        if (selection == null || pdfRunRects.isEmpty() || pdfView.pdfFile == null) {
            return;
        }

        float zoom = pdfView.getZoom();
        selectionDocRects.clear();
        for (RectF pdfRect : pdfRunRects) {
            RectF docRect = pdfView.pdfFile.pdfRectToDocument(
                    selection.pageIndex,
                    zoom,
                    pdfRect.left,
                    pdfRect.bottom,
                    pdfRect.right,
                    pdfRect.top
            );
            if (docRect != null) {
                selectionDocRects.add(docRect);
            }
        }
        joinLineGaps(selectionDocRects);
        if (!selectionDocRects.isEmpty()) {
            float offsetX = pdfView.getCurrentXOffset();
            float offsetY = pdfView.getCurrentYOffset();
            selectionShape.clear();
            for (RectF docRect : selectionDocRects) {
                selectionShape.addOnPixels(docRect, offsetX, offsetY);
            }
            selectionPaint.setColor(selectionFill(selectionColor, pdfView.isNightModeEnabled()));
            selectionShape.drawOnPixels(canvas, selectionPaint, offsetX, offsetY);
        }
        drawHandles(canvas, zoom);
    }

    private void drawHandles(Canvas canvas, float zoom) {
        drawHandle(canvas, Handle.START, zoom);
        drawHandle(canvas, Handle.END, zoom);
    }

    private void drawHandle(Canvas canvas, Handle handle, float zoom) {
        RectF docRect = handleRunDocumentRect(handle, zoom);
        if (docRect == null) {
            return;
        }

        float radius = handleRadiusFor(docRect);
        float anchorX = handleAnchorX(handle, docRect);
        float anchorY = docRect.bottom;
        boolean bulgeRight = handleBulgesRight(handle);
        float centerX = bulgeRight ? anchorX + radius : anchorX - radius;
        float centerY = anchorY + radius;
        handlePath.rewind();
        handlePath.addCircle(centerX, centerY, radius, Path.Direction.CW);
        runPath.rewind();
        if (bulgeRight) {
            runPath.addRect(anchorX, anchorY, centerX, centerY, Path.Direction.CW);
        } else {
            runPath.addRect(centerX, anchorY, anchorX, centerY, Path.Direction.CW);
        }
        handlePath.op(runPath, Path.Op.UNION);
        canvas.drawPath(handlePath, handlePaint);
        canvas.drawPath(handlePath, handleOutlinePaint);
    }

    private boolean handleBulgesRight(Handle handle) {
        return (handle == Handle.END) != isHandleEndpointRtl(handle);
    }

    private float handleRadiusFor(RectF docRect) {
        float radius = docRect.height() * 0.5f;
        return Math.max(minHandleRadius, Math.min(radius, maxHandleRadius));
    }

    private int caretAt(int page, float pdfX, float pdfY, float tolerance) {
        PdfFile pdfFile = pdfView.pdfFile;
        if (pdfFile == null) {
            return -1;
        }

        int glyph = pdfFile.charIndexAtPagePoint(page, pdfX, pdfY, tolerance);
        if (glyph < 0) {
            glyph = pdfFile.charIndexAtPagePoint(page, pdfX, pdfY, tolerance * 3f);
        }
        if (glyph < 0) {
            glyph = pdfFile.charIndexAtPagePoint(page, pdfX, pdfY, tolerance * 8f);
        }
        if (glyph < 0) {
            return -1;
        }
        if (!charBox(page, glyph, boxScratch)) {
            return glyph;
        }

        float centerX = (boxScratch[0] + boxScratch[2]) * 0.5f;
        boolean afterHalf = pdfX > centerX;
        if (TextDirectionUtil.isRtl(pdfFile.charUnicode(page, glyph))) {
            afterHalf = !afterHalf;
        }
        return afterHalf ? glyph + 1 : glyph;
    }

    private boolean beginHandleDrag(float viewX, float viewY) {
        Handle handle = handleHitTest(viewX, viewY);
        if (handle == Handle.NONE || selection == null) {
            return false;
        }

        dragging = handle;
        PointF anchor = handleTextAnchorView(handle);
        if (anchor != null) {
            dragOffsetX = viewX - anchor.x;
            dragOffsetY = viewY - anchor.y;
        } else {
            dragOffsetX = 0f;
            dragOffsetY = 0f;
        }
        int start = selection.startChar();
        int end = selection.endChar();
        if (handle == Handle.START) {
            selection.baseChar = end;
            selection.extentChar = start;
        } else {
            selection.baseChar = start;
            selection.extentChar = end;
        }
        if (anchor != null) {
            showMagnifier(anchor.x, anchor.y);
        }
        pdfView.publishDebugState();
        return true;
    }

    private void moveHandle(float viewX, float viewY) {
        PdfFile pdfFile = pdfView.pdfFile;
        if (pdfFile == null || selection == null) {
            return;
        }

        float lookupX = viewX - dragOffsetX;
        float lookupY = viewY - dragOffsetY;
        showMagnifier(lookupX, lookupY);
        float docX = -pdfView.getCurrentXOffset() + lookupX;
        float docY = -pdfView.getCurrentYOffset() + lookupY;
        PointF point = pdfFile.documentToPdf(selection.pageIndex, pdfView.getZoom(), docX, docY);
        float tolerance = viewDistanceToPdf(selection.pageIndex, handleHitTolerancePx);
        int caret = caretAt(selection.pageIndex, point.x, point.y, tolerance);
        if (caret < 0) {
            return;
        }

        int charCount = pdfFile.pageCharCount(selection.pageIndex);
        caret = clamp(caret, 0, charCount);
        if (charCount > 0) {
            if (dragging == Handle.START && caret >= selection.baseChar) {
                caret = selection.baseChar > 0 ? selection.baseChar - 1 : selection.baseChar + 1;
            } else if (dragging == Handle.END && caret <= selection.baseChar) {
                caret = selection.baseChar < charCount ? selection.baseChar + 1 : selection.baseChar - 1;
            }
            caret = clamp(caret, 0, charCount);
        }

        if (caret == selection.extentChar && !pdfRunRects.isEmpty()) {
            return;
        }

        int previousExtent = selection.extentChar;
        selection.extentChar = caret;
        rebuildRects();
        if (pdfRunRects.isEmpty()) {
            selection.extentChar = previousExtent;
            rebuildRects();
        } else {
            notifyChanged();
            pdfView.invalidate();
        }
    }

    private void notifyChanged() {
        if (selection == null || selection.isEmpty()) {
            return;
        }
        pdfView.callbacks.callOnTextSelectionChanged(
                getSelectionViewBounds(),
                selection.pageIndex
        );
        pdfView.publishDebugState();
    }

    private void endHandleDrag() {
        dragging = Handle.NONE;
        dismissMagnifier();
        notifyChanged();
        pdfView.publishDebugState();
    }

    private void showMagnifier(float viewX, float viewY) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return;
        }
        if (!magnifierCreated) {
            magnifierCreated = true;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                magnifier = new Magnifier.Builder(pdfView).build();
            } else {
                magnifier = new Magnifier(pdfView);
            }
        }
        if (magnifier != null) {
            ((Magnifier) magnifier).show(viewX, viewY);
        }
    }

    private void dismissMagnifier() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && magnifier != null) {
            ((Magnifier) magnifier).dismiss();
        }
    }

    private float viewDistanceToPdf(int page, float distancePx) {
        PdfFile pdfFile = pdfView.pdfFile;
        if (pdfFile == null || distancePx <= 0f) {
            return distancePx;
        }
        float zoom = pdfView.getZoom();
        PointF origin = pdfFile.documentToPdf(page, zoom, 0f, 0f);
        PointF shifted = pdfFile.documentToPdf(page, zoom, SCALE_PROBE_PX, 0f);
        float scale = (float) Math.hypot(shifted.x - origin.x, shifted.y - origin.y) / SCALE_PROBE_PX;
        return scale > 0f ? distancePx * scale : distancePx;
    }

    private Handle handleHitTest(float viewX, float viewY) {
        Handle bestHandle = Handle.NONE;
        float bestDistance = Float.MAX_VALUE;
        PointF start = handleCenterView(Handle.START);
        if (start != null) {
            float distance = squaredDistance(viewX, viewY, start.x, start.y);
            if (distance <= handleTouchRadius * handleTouchRadius) {
                bestHandle = Handle.START;
                bestDistance = distance;
            }
        }

        PointF end = handleCenterView(Handle.END);
        if (end != null) {
            float distance = squaredDistance(viewX, viewY, end.x, end.y);
            if (distance <= handleTouchRadius * handleTouchRadius && distance < bestDistance) {
                bestHandle = Handle.END;
            }
        }
        return bestHandle;
    }

    private PointF handleCenterView(Handle handle) {
        RectF docRect = handleRunDocumentRect(handle, pdfView.getZoom());
        if (docRect == null) {
            return null;
        }
        float radius = handleRadiusFor(docRect);
        float anchorX = handleAnchorX(handle, docRect);
        float x = handleBulgesRight(handle) ? anchorX + radius : anchorX - radius;
        float y = docRect.bottom + radius;
        return new PointF(x + pdfView.getCurrentXOffset(), y + pdfView.getCurrentYOffset());
    }

    private PointF handleTextAnchorView(Handle handle) {
        RectF docRect = handleRunDocumentRect(handle, pdfView.getZoom());
        if (docRect == null) {
            return null;
        }
        float x = handleAnchorX(handle, docRect) + pdfView.getCurrentXOffset();
        float y = docRect.centerY() + pdfView.getCurrentYOffset();
        return new PointF(x, y);
    }

    private float handleAnchorX(Handle handle, RectF docRect) {
        boolean rtl = isHandleEndpointRtl(handle);
        if (handle == Handle.START) {
            return rtl ? docRect.right : docRect.left;
        }
        return rtl ? docRect.left : docRect.right;
    }

    private boolean isHandleEndpointRtl(Handle handle) {
        if (selection == null || selectionCharCount <= 0) {
            return false;
        }
        return handle == Handle.START ? startHandleRtl : endHandleRtl;
    }

    private RectF handleRunDocumentRect(Handle handle, float zoom) {
        PdfFile pdfFile = pdfView.pdfFile;
        if (pdfFile == null || selection == null || pdfRunRects.isEmpty()) {
            return null;
        }
        RectF pdfRect = handle == Handle.START ? pdfRunRects.get(0) : pdfRunRects.get(pdfRunRects.size() - 1);
        return pdfFile.pdfRectToDocument(
                selection.pageIndex,
                zoom,
                pdfRect.left,
                pdfRect.bottom,
                pdfRect.right,
                pdfRect.top
        );
    }

    private boolean containsSelectionPoint(float viewX, float viewY) {
        PdfFile pdfFile = pdfView.pdfFile;
        if (pdfFile == null || selection == null) {
            return false;
        }
        for (RectF pdfRect : pdfRunRects) {
            RectF viewRect = selectionRectInView(pdfFile, pdfRect, pdfView.getZoom());
            if (viewRect == null) {
                continue;
            }
            if (viewRect.contains(viewX, viewY)) {
                return true;
            }
        }
        return false;
    }

    private boolean charBox(int page, int index, float[] out) {
        PdfFile pdfFile = pdfView.pdfFile;
        if (pdfFile == null) {
            return false;
        }
        if (pdfFile.looseCharBox(page, index, out) && out[2] > out[0] && out[3] > out[1]) {
            return true;
        }
        return pdfFile.tightCharBox(page, index, out) && out[2] > out[0] && out[3] > out[1];
    }

    private int[] expandWord(int page, int glyph) {
        PdfFile pdfFile = pdfView.pdfFile;
        int charCount = pdfFile.pageCharCount(page);
        if (glyph < 0 || glyph >= charCount) {
            return new int[] {0, 0};
        }
        if (!isWordChar(pdfFile.charUnicode(page, glyph))) {
            return new int[] {glyph, glyph + 1};
        }

        int start = glyph;
        int end = glyph;
        while (start > 0 && isWordChar(pdfFile.charUnicode(page, start - 1))) {
            start--;
        }
        while (end + 1 < charCount && isWordChar(pdfFile.charUnicode(page, end + 1))) {
            end++;
        }
        return new int[] {start, end + 1};
    }

    private void rebuildRects() {
        pdfRunRects.clear();
        selectionCharCount = 0;
        startHandleRtl = false;
        endHandleRtl = false;
        PdfFile pdfFile = pdfView.pdfFile;
        if (pdfFile == null || selection == null || selection.isEmpty()) {
            return;
        }

        int page = selection.pageIndex;
        int charCount = pdfFile.pageCharCount(page);
        selectionCharCount = charCount;
        int start = Math.max(0, Math.min(selection.startChar(), charCount));
        int end = Math.max(start, Math.min(selection.endChar(), charCount));
        if (end <= start) {
            return;
        }

        startHandleRtl = TextDirectionUtil.isRtl(pdfFile.charUnicode(page, clamp(selection.startChar(), 0, charCount - 1)));
        endHandleRtl = TextDirectionUtil.isRtl(pdfFile.charUnicode(page, clamp(selection.endChar() - 1, 0, charCount - 1)));

        float[] values = pdfFile.textRects(page, start, end - start);
        groupLines(values, new LooseGlyphLookup() {
            @Override
            public int charIndexAtPoint(float x, float y, float tolerance) {
                return pdfFile.charIndexAtPagePoint(page, x, y, tolerance);
            }

            @Override
            public boolean looseCharBox(int glyph, float[] out) {
                return pdfFile.looseCharBox(page, glyph, out);
            }
        }, boxScratch, pdfRunRects);
    }

    interface LooseGlyphLookup {
        int charIndexAtPoint(float x, float y, float tolerance);
        boolean looseCharBox(int glyph, float[] out);
    }

    static List<RectF> groupLines(float[] values, LooseGlyphLookup lookup, float[] boxScratch) {
        List<RectF> output = new ArrayList<>();
        groupLines(values, lookup, boxScratch, output);
        return output;
    }

    private static void groupLines(float[] values, LooseGlyphLookup lookup, float[] boxScratch,
                                   List<RectF> output) {
        List<RectF> runs = new ArrayList<>();
        for (int i = 0; i + 3 < values.length; i += 4) {
            float left = Math.min(values[i], values[i + 2]);
            float right = Math.max(values[i], values[i + 2]);
            float bottom = Math.min(values[i + 1], values[i + 3]);
            float top = Math.max(values[i + 1], values[i + 3]);
            if (right > left && top > bottom) {
                runs.add(pdfRect(left, bottom, right, top));
            }
        }

        int index = 0;
        while (index < runs.size()) {
            float lineTop = runs.get(index).top;
            float lineBottom = runs.get(index).bottom;
            int lineEnd = index + 1;
            while (lineEnd < runs.size() && isSameLine(lineTop, lineBottom, runs.get(lineEnd))) {
                lineTop = Math.max(lineTop, runs.get(lineEnd).top);
                lineBottom = Math.min(lineBottom, runs.get(lineEnd).bottom);
                lineEnd++;
            }
            appendLineRects(lookup, boxScratch, output, runs.subList(index, lineEnd), lineTop, lineBottom);
            index = lineEnd;
        }
    }

    private static boolean isSameLine(float lineTop, float lineBottom, RectF run) {
        float overlap = Math.min(lineTop, run.top) - Math.max(lineBottom, run.bottom);
        float smaller = Math.min(lineTop - lineBottom, run.top - run.bottom);
        return smaller > 0f && overlap / smaller >= LINE_OVERLAP_THRESHOLD;
    }

    private static void appendLineRects(LooseGlyphLookup lookup, float[] boxScratch,
                                        List<RectF> output, List<RectF> lineRuns,
                                        float tightTop, float tightBottom) {
        float tightHeight = tightTop - tightBottom;
        if (tightHeight <= 0f || lineRuns.isEmpty()) {
            return;
        }

        float top = tightTop;
        float bottom = tightBottom;
        boolean loosened = false;
        RectF firstRun = lineRuns.get(0);
        int glyph = lookup.charIndexAtPoint((firstRun.left + firstRun.right) * 0.5f,
                (tightTop + tightBottom) * 0.5f, tightHeight * 0.5f);
        if (glyph >= 0 && lookup.looseCharBox(glyph, boxScratch)) {
            float looseBottom = Math.min(boxScratch[1], boxScratch[3]);
            float looseTop = Math.max(boxScratch[1], boxScratch[3]);
            float looseHeight = looseTop - looseBottom;
            if (looseHeight > 0f && looseHeight <= LOOSE_HEIGHT_LIMIT_FACTOR * tightHeight) {
                top = Math.max(top, looseTop);
                bottom = Math.min(bottom, looseBottom);
                loosened = true;
            }
        }
        if (!loosened) {
            float pad = FALLBACK_LINE_PAD_FACTOR * tightHeight;
            top += pad;
            bottom -= pad;
        }

        List<RectF> sorted = new ArrayList<>(lineRuns);
        Collections.sort(sorted, new Comparator<RectF>() {
            @Override
            public int compare(RectF a, RectF b) {
                return Float.compare(a.left, b.left);
            }
        });
        float maxGap = LINE_MERGE_GAP_FACTOR * (top - bottom);
        RectF current = null;
        for (RectF run : sorted) {
            if (current != null && run.left - current.right <= maxGap) {
                current.right = Math.max(current.right, run.right);
            } else {
                current = pdfRect(run.left, bottom, run.right, top);
                output.add(current);
            }
        }
    }

    private static RectF pdfRect(float left, float bottom, float right, float top) {
        RectF rect = new RectF();
        rect.left = left;
        rect.top = top;
        rect.right = right;
        rect.bottom = bottom;
        return rect;
    }

    static String normalizeCopiedText(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        return Normalizer.normalize(PdfiumCore.mapPresentationFormMarks(text), Normalizer.Form.NFKC)
                .replace("\uFFFE\r\n", "")
                .replace("\uFFFE\n", "")
                .replace("\uFFFE\r", "")
                .replace("\uFFFE", "")
                .replace("\u200B", "")
                .replace("\r\n", "\n")
                .replace('\r', '\n');
    }

    static boolean isWordChar(int codePoint) {
        return Character.isLetterOrDigit(codePoint)
                || codePoint == '_'
                || Character.getType(codePoint) == Character.NON_SPACING_MARK;
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(value, max));
    }

    private float squaredDistance(float x1, float y1, float x2, float y2) {
        float dx = x1 - x2;
        float dy = y1 - y2;
        return dx * dx + dy * dy;
    }
}
