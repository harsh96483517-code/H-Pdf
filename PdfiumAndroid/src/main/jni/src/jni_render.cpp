#include "jni_shared.hpp"

static volatile bool timingLogsEnabled = false;

struct rgb {
    uint8_t red;
    uint8_t green;
    uint8_t blue;
};

uint16_t rgbTo565(rgb *color) {
    return ((color->red >> 3) << 11) | ((color->green >> 2) << 5) | (color->blue >> 3);
}

void rgbBitmapTo565(void *source, int sourceStride, void *dest, AndroidBitmapInfo *info) {
    rgb *srcLine;
    uint16_t *dstLine;
    int y, x;
    for (y = 0; y < info->height; y++) {
        srcLine = (rgb*) source;
        dstLine = (uint16_t*) dest;
        for (x = 0; x < info->width; x++) {
            dstLine[x] = rgbTo565(&srcLine[x]);
        }
        source = (char*) source + sourceStride;
        dest = (char*) dest + info->stride;
    }
}

extern "C" { //For JNI support

static void renderPageInternal(
    FPDF_PAGE page,
    ANativeWindow_Buffer *windowBuffer,
    int startX, int startY,
    int canvasHorSize, int canvasVerSize,
    int drawSizeHor, int drawSizeVer,
    bool renderAnnot
) {

    FPDF_BITMAP pdfBitmap = FPDFBitmap_CreateEx(
        canvasHorSize,
        canvasVerSize,
        FPDFBitmap_BGRA,
        windowBuffer->bits,
        (int)(windowBuffer->stride) * 4
    );

    /*LOGD("Start X: %d", startX);
    LOGD("Start Y: %d", startY);
    LOGD("Canvas Hor: %d", canvasHorSize);
    LOGD("Canvas Ver: %d", canvasVerSize);
    LOGD("Draw Hor: %d", drawSizeHor);
    LOGD("Draw Ver: %d", drawSizeVer);*/

    if(drawSizeHor < canvasHorSize || drawSizeVer < canvasVerSize){
        FPDFBitmap_FillRect( pdfBitmap, 0, 0, canvasHorSize, canvasVerSize,
                             0x848484FF); //Gray
    }

    int baseHorSize = (canvasHorSize < drawSizeHor)? canvasHorSize : drawSizeHor;
    int baseVerSize = (canvasVerSize < drawSizeVer)? canvasVerSize : drawSizeVer;
    int baseX = (startX < 0)? 0 : startX;
    int baseY = (startY < 0)? 0 : startY;
    int flags = FPDF_REVERSE_BYTE_ORDER;

    if(renderAnnot) {
    	flags |= FPDF_ANNOT;
    }

    FPDFBitmap_FillRect( pdfBitmap, baseX, baseY, baseHorSize, baseVerSize,
                         0xFFFFFFFF); //White

    FPDF_RenderPageBitmap( pdfBitmap, page,
                           startX, startY,
                           drawSizeHor, drawSizeVer,
                           0, flags );

    FPDFBitmap_Destroy(pdfBitmap);
}

JNI_FUNC(void, PdfiumCore, nativeRenderPage)(JNI_ARGS, jlong pagePtr, jobject objSurface,
                                             jint dpi, jint startX, jint startY,
                                             jint drawSizeHor, jint drawSizeVer,
                                             jboolean renderAnnot){
    ANativeWindow *nativeWindow = ANativeWindow_fromSurface(env, objSurface);
    if(nativeWindow == NULL){
        LOGE("native window pointer null");
        return;
    }
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);

    if(page == NULL || nativeWindow == NULL){
        LOGE("Render page pointers invalid");
        return;
    }

    if(ANativeWindow_getFormat(nativeWindow) != WINDOW_FORMAT_RGBA_8888){
        LOGD("Set format to RGBA_8888");
        ANativeWindow_setBuffersGeometry( nativeWindow,
                                          ANativeWindow_getWidth(nativeWindow),
                                          ANativeWindow_getHeight(nativeWindow),
                                          WINDOW_FORMAT_RGBA_8888 );
    }

    ANativeWindow_Buffer buffer;
    int ret;
    if( (ret = ANativeWindow_lock(nativeWindow, &buffer, NULL)) != 0 ){
        LOGE("Locking native window failed: %s", strerror(ret * -1));
        return;
    }

    renderPageInternal(page, &buffer,
                       (int)startX, (int)startY,
                       buffer.width, buffer.height,
                       (int)drawSizeHor, (int)drawSizeVer,
                       (bool)renderAnnot);

    ANativeWindow_unlockAndPost(nativeWindow);
    ANativeWindow_release(nativeWindow);
}

/*
 * Breakdown of nativeRenderPageBitmap
 * 1. Validity Checks: Initially, the function checks for null pointers in the page and bitmap
 *    objects, which is a standard safety measure.
 *
 * 2. Bitmap Info Retrieval: It retrieves bitmap properties like width, height, and format.
 *    The function expects the bitmap format to be either RGBA_8888 or RGB_565, which are
 *    common for image handling in Android.
 *
 * 3. Locking Bitmap Pixels: Before drawing into the bitmap, it locks the pixels to prevent
 *    other processes from modifying them simultaneously.
 *
 * 4. Buffer Setup: Depending on the bitmap format, it prepares the buffer that will be used for drawing:
 *     - RGBA_8888: Directly uses the locked bitmap memory.
 *     - RGB_565  : Allocates a temporary buffer to be used for the operation, requiring a
 *                  conversion later on.
 *
 * 5. PDF Bitmap Creation: Creates an FPDF_BITMAP using FPDFBitmap_CreateEx, which is
 * directly tied to the buffer prepared earlier.
 *
 * 6. Drawing Background: Fills the entire bitmap area with a gray color if the specified
 *    drawing size is smaller than the canvas size, providing a default background.
 *
 * 7. Rendering the PDF Page: Renders the page into the bitmap using FPDF_RenderPageBitmap.
 *    If annotations are enabled, it also renders annotations with FPDF_ANNOT.
 *
 * 8. Form Handling: Initializes form handling and renders form fields onto the bitmap,
 *    which is crucial for PDFs that contain forms.
 *
 * 9. Handling RGB_565 Format: If the format was RGB_565, it converts the temporary buffer
 *    to RGB_565 format and copies it back to the bitmap.
 *
 * 10. Cleaning Up: Finally, it unlocks the bitmap pixels and cleans up resources like
 *     the temporary buffer if it was used.
 * */
JNI_FUNC(void, PdfiumCore, nativeRenderPageBitmap)(JNI_ARGS, jlong docPtr, jlong pagePtr, jobject bitmap,
                                             jint dpi, jint startX, jint startY,
                                             jint drawSizeHor, jint drawSizeVer,
                                             jboolean renderAnnot){

    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);

    if(page == NULL || bitmap == NULL){
        LOGE("Render page pointers invalid");
        return;
    }

    AndroidBitmapInfo info;
    int ret;
    if((ret = AndroidBitmap_getInfo(env, bitmap, &info)) < 0) {
        LOGE("Fetching bitmap info failed: %s", strerror(ret * -1));
        return;
    }

    int canvasHorSize = info.width;
    int canvasVerSize = info.height;

    if(info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 && info.format != ANDROID_BITMAP_FORMAT_RGB_565){
        LOGE("Bitmap format must be RGBA_8888 or RGB_565");
        return;
    }

    void *addr;
    if( (ret = AndroidBitmap_lockPixels(env, bitmap, &addr)) != 0 ){
        LOGE("Locking bitmap failed: %s", strerror(ret * -1));
        return;
    }

    double startMs = monotonicMillis();

    void *tmp;
    int format;
    int sourceStride;
    bool usesScratchBuffer = info.format == ANDROID_BITMAP_FORMAT_RGB_565;
    if (usesScratchBuffer) {
        tmp = malloc((size_t) canvasVerSize * canvasHorSize * sizeof(rgb));
        if (tmp == NULL) {
            LOGE("Scratch buffer allocation failed for %dx%d", canvasHorSize, canvasVerSize);
            AndroidBitmap_unlockPixels(env, bitmap);
            return;
        }
        sourceStride = canvasHorSize * sizeof(rgb);
        format = FPDFBitmap_BGR;
    } else {
        tmp = addr;
        sourceStride = info.stride;
        format = FPDFBitmap_BGRA;
    }

    FPDF_BITMAP pdfBitmap = FPDFBitmap_CreateEx( canvasHorSize, canvasVerSize,
                                                     format, tmp, sourceStride);
    if (pdfBitmap == NULL) {
        LOGE("FPDFBitmap_CreateEx failed for %dx%d", canvasHorSize, canvasVerSize);
        if (usesScratchBuffer) {
            free(tmp);
        }
        AndroidBitmap_unlockPixels(env, bitmap);
        return;
    }

    /*LOGD("Start X: %d", startX);
    LOGD("Start Y: %d", startY);
    LOGD("Canvas Hor: %d", canvasHorSize);
    LOGD("Canvas Ver: %d", canvasVerSize);
    LOGD("Draw Hor: %d", drawSizeHor);
    LOGD("Draw Ver: %d", drawSizeVer);*/

    if(drawSizeHor < canvasHorSize || drawSizeVer < canvasVerSize){
        FPDFBitmap_FillRect( pdfBitmap, 0, 0, canvasHorSize, canvasVerSize,
                             0x848484FF); //Gray
    }

    int baseHorSize = (canvasHorSize < drawSizeHor)? canvasHorSize : (int)drawSizeHor;
    int baseVerSize = (canvasVerSize < drawSizeVer)? canvasVerSize : (int)drawSizeVer;
    int baseX = (startX < 0)? 0 : (int)startX;
    int baseY = (startY < 0)? 0 : (int)startY;
    int flags = FPDF_REVERSE_BYTE_ORDER;

    if(renderAnnot) {
    	flags |= FPDF_ANNOT;
    }

    FPDFBitmap_FillRect( pdfBitmap, baseX, baseY, baseHorSize, baseVerSize,
                         0xFFFFFFFF); //White

    double pageStartMs = monotonicMillis();
    FPDF_RenderPageBitmap(
        pdfBitmap, page, startX, startY, (int)drawSizeHor, (int)drawSizeVer, 0, flags
    );

    double formsStartMs = monotonicMillis();
    DocumentFile *doc = reinterpret_cast<DocumentFile*>(docPtr);

    FPDF_FORMHANDLE formHandle = ensureFormHandle(doc);
    if (formHandle != NULL) {
        FPDF_FFLDraw(
            formHandle, pdfBitmap, page, startX, startY, (int)drawSizeHor, (int)drawSizeVer, 0, flags
        );
    }

    double convertStartMs = monotonicMillis();
    FPDFBitmap_Destroy(pdfBitmap);
    if (usesScratchBuffer) {
        rgbBitmapTo565(tmp, sourceStride, addr, &info);
        free(tmp);
    }

    AndroidBitmap_unlockPixels(env, bitmap);

    double endMs = monotonicMillis();
    if (timingLogsEnabled) {
        LOGD("renderPageBitmap: %dx%d in %.1f ms (page %.1f, forms %.1f, convert %.1f)",
             canvasHorSize, canvasVerSize,
             endMs - startMs,
             formsStartMs - pageStartMs,
             convertStartMs - formsStartMs,
             endMs - convertStartMs);
    }
    (void) pageStartMs;
    (void) formsStartMs;
    (void) convertStartMs;
    (void) endMs;
}

static const double kChunkBudgetMs = 3.0;

struct ChunkPauseState {
    double chunkStartMs;
    double budgetMs;
};

static FPDF_BOOL chunkNeedToPauseNow(IFSDK_PAUSE *pause) {
    ChunkPauseState *state = reinterpret_cast<ChunkPauseState*>(pause->user);
    if (state == NULL) {
        return 0;
    }
    return (monotonicMillis() - state->chunkStartMs) > state->budgetMs ? 1 : 0;
}

struct ChunkRenderContext {
    FPDF_BITMAP pdfBitmap;
    void *tmp;
    void *addr;
    int format;
    AndroidBitmapInfo info;
    int canvasHorSize;
    int canvasVerSize;
    int sourceStride;
    int startX;
    int startY;
    int drawSizeHor;
    int drawSizeVer;
    int flags;
    double startMs;
    double pageStartMs;
    double maxChunkMs;
    int chunkCount;
    int status;
    IFSDK_PAUSE pause;
    ChunkPauseState pauseState;
};

JNI_FUNC(jlong, PdfiumCore, nativeRenderChunkedStart)(JNI_ARGS, jlong docPtr, jlong pagePtr, jobject bitmap,
                                             jint startX, jint startY,
                                             jint drawSizeHor, jint drawSizeVer,
                                             jboolean renderAnnot, jint extraFlags){
    (void) docPtr;

    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);

    if(page == NULL || bitmap == NULL){
        LOGE("Render page pointers invalid");
        return 0;
    }

    AndroidBitmapInfo info;
    int ret;
    if((ret = AndroidBitmap_getInfo(env, bitmap, &info)) < 0) {
        LOGE("Fetching bitmap info failed: %s", strerror(ret * -1));
        return 0;
    }

    int canvasHorSize = info.width;
    int canvasVerSize = info.height;

    if(info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 && info.format != ANDROID_BITMAP_FORMAT_RGB_565){
        LOGE("Bitmap format must be RGBA_8888 or RGB_565");
        return 0;
    }

    void *addr;
    if( (ret = AndroidBitmap_lockPixels(env, bitmap, &addr)) != 0 ){
        LOGE("Locking bitmap failed: %s", strerror(ret * -1));
        return 0;
    }

    double startMs = monotonicMillis();

    void *tmp;
    int format;
    int sourceStride;
    if (info.format == ANDROID_BITMAP_FORMAT_RGB_565) {
        tmp = malloc((size_t) canvasVerSize * canvasHorSize * sizeof(rgb));
        if (tmp == NULL) {
            LOGE("Scratch buffer allocation failed for %dx%d", canvasHorSize, canvasVerSize);
            AndroidBitmap_unlockPixels(env, bitmap);
            return 0;
        }
        sourceStride = canvasHorSize * sizeof(rgb);
        format = FPDFBitmap_BGR;
    } else {
        tmp = addr;
        sourceStride = info.stride;
        format = FPDFBitmap_BGRA;
    }

    FPDF_BITMAP pdfBitmap = FPDFBitmap_CreateEx( canvasHorSize, canvasVerSize,
                                                     format, tmp, sourceStride);
    if (pdfBitmap == NULL) {
        LOGE("FPDFBitmap_CreateEx failed for %dx%d", canvasHorSize, canvasVerSize);
        if (info.format == ANDROID_BITMAP_FORMAT_RGB_565) {
            free(tmp);
        }
        AndroidBitmap_unlockPixels(env, bitmap);
        return 0;
    }

    if(drawSizeHor < canvasHorSize || drawSizeVer < canvasVerSize){
        FPDFBitmap_FillRect( pdfBitmap, 0, 0, canvasHorSize, canvasVerSize,
                             0x848484FF);
    }

    int baseHorSize = (canvasHorSize < drawSizeHor)? canvasHorSize : (int)drawSizeHor;
    int baseVerSize = (canvasVerSize < drawSizeVer)? canvasVerSize : (int)drawSizeVer;
    int baseX = (startX < 0)? 0 : (int)startX;
    int baseY = (startY < 0)? 0 : (int)startY;
    int flags = FPDF_REVERSE_BYTE_ORDER;

    if(renderAnnot) {
    	flags |= FPDF_ANNOT;
    }
    flags |= extraFlags;

    FPDFBitmap_FillRect( pdfBitmap, baseX, baseY, baseHorSize, baseVerSize,
                         0xFFFFFFFF);

    ChunkRenderContext *ctx = new ChunkRenderContext();
    ctx->pdfBitmap = pdfBitmap;
    ctx->tmp = (info.format == ANDROID_BITMAP_FORMAT_RGB_565) ? tmp : NULL;
    ctx->addr = addr;
    ctx->format = format;
    ctx->info = info;
    ctx->canvasHorSize = canvasHorSize;
    ctx->canvasVerSize = canvasVerSize;
    ctx->sourceStride = sourceStride;
    ctx->startX = startX;
    ctx->startY = startY;
    ctx->drawSizeHor = drawSizeHor;
    ctx->drawSizeVer = drawSizeVer;
    ctx->flags = flags;
    ctx->startMs = startMs;
    ctx->chunkCount = 1;
    ctx->pauseState.budgetMs = kChunkBudgetMs;
    ctx->pause.version = 1;
    ctx->pause.NeedToPauseNow = &chunkNeedToPauseNow;
    ctx->pause.user = &ctx->pauseState;

    ctx->pageStartMs = monotonicMillis();
    ctx->pauseState.chunkStartMs = ctx->pageStartMs;
    ctx->status = FPDF_RenderPageBitmap_Start(
        pdfBitmap, page, startX, startY, (int)drawSizeHor, (int)drawSizeVer, 0, flags, &ctx->pause
    );
    ctx->maxChunkMs = monotonicMillis() - ctx->pauseState.chunkStartMs;

    return reinterpret_cast<jlong>(ctx);
}

JNI_FUNC(jint, PdfiumCore, nativeRenderChunkedStatus)(JNI_ARGS, jlong ctxPtr){
    ChunkRenderContext *ctx = reinterpret_cast<ChunkRenderContext*>(ctxPtr);
    if (ctx == NULL) {
        return FPDF_RENDER_FAILED;
    }
    return ctx->status;
}

JNI_FUNC(jint, PdfiumCore, nativeRenderChunkedContinue)(JNI_ARGS, jlong ctxPtr, jlong pagePtr){
    ChunkRenderContext *ctx = reinterpret_cast<ChunkRenderContext*>(ctxPtr);
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    if (ctx == NULL || page == NULL) {
        return FPDF_RENDER_FAILED;
    }
    ctx->pauseState.chunkStartMs = monotonicMillis();
    ctx->status = FPDF_RenderPage_Continue(page, &ctx->pause);
    double chunkMs = monotonicMillis() - ctx->pauseState.chunkStartMs;
    if (chunkMs > ctx->maxChunkMs) {
        ctx->maxChunkMs = chunkMs;
    }
    ctx->chunkCount++;
    return ctx->status;
}

JNI_FUNC(void, PdfiumCore, nativeRenderChunkedClose)(JNI_ARGS, jlong ctxPtr, jlong docPtr, jlong pagePtr,
                                             jobject bitmap, jboolean drawForms,
                                             jboolean pageAlive, jboolean completed){
    ChunkRenderContext *ctx = reinterpret_cast<ChunkRenderContext*>(ctxPtr);
    if (ctx == NULL) {
        return;
    }
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);

    double formsStartMs = monotonicMillis();
    if (pageAlive && page != NULL) {
        FPDF_RenderPage_Close(page);
    }

    if (completed && drawForms && pageAlive && page != NULL) {
        DocumentFile *doc = reinterpret_cast<DocumentFile*>(docPtr);
        FPDF_FORMHANDLE formHandle = ensureFormHandle(doc);
        if (formHandle != NULL) {
            FPDF_FFLDraw(
                formHandle, ctx->pdfBitmap, page, ctx->startX, ctx->startY,
                (int)ctx->drawSizeHor, (int)ctx->drawSizeVer, 0, ctx->flags
            );
        }
    }

    double convertStartMs = monotonicMillis();
    FPDFBitmap_Destroy(ctx->pdfBitmap);
    if (completed && ctx->tmp != NULL) {
        rgbBitmapTo565(ctx->tmp, ctx->sourceStride, ctx->addr, &ctx->info);
    }
    if (ctx->tmp != NULL) {
        free(ctx->tmp);
    }
    if (bitmap != NULL) {
        AndroidBitmap_unlockPixels(env, bitmap);
    }

    double endMs = monotonicMillis();
    if (timingLogsEnabled) {
        LOGD("renderPageBitmapChunked: %dx%d in %.1f ms (page %.1f, forms %.1f, convert %.1f, chunks %d, maxChunk %.1f)",
             ctx->canvasHorSize, ctx->canvasVerSize,
             endMs - ctx->startMs,
             formsStartMs - ctx->pageStartMs,
             convertStartMs - formsStartMs,
             endMs - convertStartMs,
             ctx->chunkCount,
             ctx->maxChunkMs);
    }

    delete ctx;
}

JNI_FUNC(void, PdfiumCore, nativeSetTimingLogsEnabled)(JNI_ARGS, jboolean enabled){
    timingLogsEnabled = enabled;
}

}//extern C
