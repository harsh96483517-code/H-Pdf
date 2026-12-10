#include "jni_shared.hpp"

extern "C" { //For JNI support

static const int kMaxImageFormDepth = 16;
static const size_t kMaxImageRegions = 1024;
static const size_t kMaxPageItems = 20000;
static const float kClipTolerance = 0.01f;
static const double kMaxAlphaCheckPixels = 4000000.0;
static const float kTextCoverShare = 0.1f;

struct UserBox {
    float left;
    float bottom;
    float right;
    float top;
};

struct UserPoint {
    float x;
    float y;
};

struct ClipPolygon {
    std::vector<UserPoint> points;
    bool simple;
};

struct PageItem {
    bool image;
    UserBox box;
    float quad[8];
    FPDF_PAGEOBJECT object;
    FS_MATRIX matrix;
    bool topLevel;
};

static FS_MATRIX concatMatrix(const FS_MATRIX& inner, const FS_MATRIX& outer) {
    FS_MATRIX result;
    result.a = inner.a * outer.a + inner.b * outer.c;
    result.b = inner.a * outer.b + inner.b * outer.d;
    result.c = inner.c * outer.a + inner.d * outer.c;
    result.d = inner.c * outer.b + inner.d * outer.d;
    result.e = inner.e * outer.a + inner.f * outer.c + outer.e;
    result.f = inner.e * outer.b + inner.f * outer.d + outer.f;
    return result;
}

static void transformPoint(const FS_MATRIX& m, float x, float y, float* outX, float* outY) {
    *outX = m.a * x + m.c * y + m.e;
    *outY = m.b * x + m.d * y + m.f;
}

static bool intersectBox(UserBox* box, const UserBox& other) {
    box->left = std::max(box->left, other.left);
    box->bottom = std::max(box->bottom, other.bottom);
    box->right = std::min(box->right, other.right);
    box->top = std::min(box->top, other.top);
    return box->left < box->right && box->bottom < box->top;
}

static float boxArea(const UserBox& box) {
    if (!(box.right > box.left) || !(box.top > box.bottom)) {
        return 0;
    }
    return (box.right - box.left) * (box.top - box.bottom);
}

static UserBox pointsBox(const float* xy, int count) {
    UserBox box = {xy[0], xy[1], xy[0], xy[1]};
    for (int i = 1; i < count; i++) {
        box.left = std::min(box.left, xy[i * 2]);
        box.bottom = std::min(box.bottom, xy[i * 2 + 1]);
        box.right = std::max(box.right, xy[i * 2]);
        box.top = std::max(box.top, xy[i * 2 + 1]);
    }
    return box;
}

static void appendObjectClip(FPDF_PAGEOBJECT object, const FS_MATRIX& toPage, std::vector<ClipPolygon>& clips) {
    FPDF_CLIPPATH clip = FPDFPageObj_GetClipPath(object);
    if (clip == NULL) {
        return;
    }
    int pathCount = FPDFClipPath_CountPaths(clip);
    for (int p = 0; p < pathCount; p++) {
        int segmentCount = FPDFClipPath_CountPathSegments(clip, p);
        ClipPolygon polygon;
        polygon.simple = true;
        for (int s = 0; s < segmentCount; s++) {
            FPDF_PATHSEGMENT segment = FPDFClipPath_GetPathSegment(clip, p, s);
            float x;
            float y;
            if (segment == NULL || !FPDFPathSegment_GetPoint(segment, &x, &y)) {
                polygon.simple = false;
                continue;
            }
            int type = FPDFPathSegment_GetType(segment);
            if (type == FPDF_SEGMENT_BEZIERTO || type == FPDF_SEGMENT_UNKNOWN
                    || (type == FPDF_SEGMENT_MOVETO && s > 0)) {
                polygon.simple = false;
            }
            UserPoint point;
            transformPoint(toPage, x, y, &point.x, &point.y);
            polygon.points.push_back(point);
        }
        if (!polygon.points.empty()) {
            clips.push_back(polygon);
        }
    }
}

static std::vector<UserPoint> distinctCorners(const ClipPolygon& polygon) {
    std::vector<UserPoint> corners = polygon.points;
    if (corners.size() > 1) {
        const UserPoint& first = corners.front();
        const UserPoint& last = corners.back();
        if (fabsf(first.x - last.x) <= kClipTolerance && fabsf(first.y - last.y) <= kClipTolerance) {
            corners.pop_back();
        }
    }
    return corners;
}

static bool isAxisAlignedRect(const std::vector<UserPoint>& corners) {
    if (corners.size() != 4) {
        return false;
    }
    for (size_t i = 0; i < 4; i++) {
        const UserPoint& a = corners[i];
        const UserPoint& b = corners[(i + 1) % 4];
        if (fabsf(a.x - b.x) > kClipTolerance && fabsf(a.y - b.y) > kClipTolerance) {
            return false;
        }
    }
    return true;
}

static bool convexContains(const std::vector<UserPoint>& corners, const float* quad) {
    size_t n = corners.size();
    if (n < 3) {
        return false;
    }
    float sign = 0;
    for (size_t i = 0; i < n; i++) {
        const UserPoint& a = corners[i];
        const UserPoint& b = corners[(i + 1) % n];
        for (int c = 0; c < 4; c++) {
            float cross = (b.x - a.x) * (quad[c * 2 + 1] - a.y) - (b.y - a.y) * (quad[c * 2] - a.x);
            if (fabsf(cross) <= kClipTolerance) {
                continue;
            }
            if (sign == 0) {
                sign = cross > 0 ? 1 : -1;
            } else if ((cross > 0 ? 1 : -1) != sign) {
                return false;
            }
        }
    }
    return true;
}

static bool applyClips(const std::vector<ClipPolygon>& clips, const float* quad, UserBox* box) {
    for (const ClipPolygon& polygon : clips) {
        std::vector<UserPoint> corners = distinctCorners(polygon);
        std::vector<float> xy;
        for (const UserPoint& point : corners) {
            xy.push_back(point.x);
            xy.push_back(point.y);
        }
        if (xy.empty()) {
            continue;
        }
        if (polygon.simple && isAxisAlignedRect(corners)) {
            if (!intersectBox(box, pointsBox(xy.data(), (int)corners.size()))) {
                return false;
            }
            continue;
        }
        if (!polygon.simple || !convexContains(corners, quad)) {
            return false;
        }
    }
    return true;
}

static bool isColorImage(FPDF_PAGEOBJECT object, FPDF_PAGE page) {
    FPDF_IMAGEOBJ_METADATA metadata;
    if (!FPDFImageObj_GetImageMetadata(object, page, &metadata)) {
        return false;
    }
    return metadata.bits_per_pixel != 1;
}

static bool hasTransparentPixels(FPDF_DOCUMENT document, FPDF_PAGE page, FPDF_PAGEOBJECT object,
                                 const FS_MATRIX& matrix, const UserBox* visible) {
    if (fabsf(matrix.b) > kClipTolerance || fabsf(matrix.c) > kClipTolerance) {
        return false;
    }
    double width = ceil(fabs((double)matrix.a));
    double height = ceil(fabs((double)matrix.d));
    if (width < 4 || height < 4 || width * height > kMaxAlphaCheckPixels) {
        return false;
    }
    FPDF_BITMAP bitmap = FPDFImageObj_GetRenderedBitmap(document, page, object);
    if (bitmap == NULL) {
        return false;
    }
    bool transparent = false;
    int bitmapWidth = FPDFBitmap_GetWidth(bitmap);
    int bitmapHeight = FPDFBitmap_GetHeight(bitmap);
    int stride = FPDFBitmap_GetStride(bitmap);
    const unsigned char* buffer = static_cast<const unsigned char*>(FPDFBitmap_GetBuffer(bitmap));
    if (FPDFBitmap_GetFormat(bitmap) == FPDFBitmap_BGRA && buffer != NULL
            && bitmapWidth > 2 && bitmapHeight > 2) {
        float minX = matrix.e + std::min(matrix.a, 0.0f);
        float minY = matrix.f + std::min(matrix.d, 0.0f);
        long total = 0;
        long clear = 0;
        for (int y = 1; y < bitmapHeight - 1; y++) {
            const unsigned char* row = buffer + (size_t)y * stride;
            float pageY = minY + (bitmapHeight - y - 0.5f);
            for (int x = 1; x < bitmapWidth - 1; x++) {
                float pageX = minX + x + 0.5f;
                if (visible != NULL && (pageX < visible->left + 1 || pageX > visible->right - 1
                        || pageY < visible->bottom + 1 || pageY > visible->top - 1)) {
                    continue;
                }
                total++;
                if (row[x * 4 + 3] < 128) {
                    clear++;
                }
            }
        }
        transparent = total > 0 && clear * 100 > total;
    }
    FPDFBitmap_Destroy(bitmap);
    return transparent;
}

static void collectPageItems(FPDF_PAGE page, FPDF_PAGEOBJECT form, const FS_MATRIX& toPage,
                             const std::vector<ClipPolygon>& inheritedClips, bool insideTransparency,
                             int depth, std::vector<PageItem>& items, size_t* imageCount) {
    int count = form == NULL ? FPDFPage_CountObjects(page) : FPDFFormObj_CountObjects(form);
    for (int i = 0; i < count; i++) {
        if (items.size() >= kMaxPageItems || *imageCount >= kMaxImageRegions) {
            return;
        }
        FPDF_PAGEOBJECT object = form == NULL ? FPDFPage_GetObject(page, i)
                                              : FPDFFormObj_GetObject(form, (unsigned long)i);
        if (object == NULL) {
            continue;
        }
        int type = FPDFPageObj_GetType(object);
        if (type != FPDF_PAGEOBJ_IMAGE && type != FPDF_PAGEOBJ_FORM && type != FPDF_PAGEOBJ_TEXT) {
            continue;
        }
        if (type == FPDF_PAGEOBJ_TEXT) {
            float left;
            float bottom;
            float right;
            float top;
            if (!FPDFPageObj_GetBounds(object, &left, &bottom, &right, &top)) {
                continue;
            }
            PageItem item = {};
            item.image = false;
            float corners[8] = {left, bottom, right, bottom, right, top, left, top};
            for (int c = 0; c < 4; c++) {
                transformPoint(toPage, corners[c * 2], corners[c * 2 + 1], &item.quad[c * 2], &item.quad[c * 2 + 1]);
            }
            item.box = pointsBox(item.quad, 4);
            items.push_back(item);
            continue;
        }
        FS_MATRIX matrix;
        if (!FPDFPageObj_GetMatrix(object, &matrix)) {
            continue;
        }
        std::vector<ClipPolygon> clips = inheritedClips;
        appendObjectClip(object, toPage, clips);
        FS_MATRIX objectToPage = concatMatrix(matrix, toPage);
        bool transparent = insideTransparency || FPDFPageObj_HasTransparency(object);
        if (type == FPDF_PAGEOBJ_FORM) {
            if (depth < kMaxImageFormDepth) {
                collectPageItems(page, object, objectToPage, clips, transparent, depth + 1, items, imageCount);
            }
            continue;
        }
        if (transparent || !isColorImage(object, page)) {
            continue;
        }
        PageItem item = {};
        item.image = true;
        item.object = object;
        item.matrix = matrix;
        item.topLevel = depth == 0;
        static const float unitCorners[4][2] = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        for (int c = 0; c < 4; c++) {
            transformPoint(objectToPage, unitCorners[c][0], unitCorners[c][1], &item.quad[c * 2], &item.quad[c * 2 + 1]);
        }
        item.box = pointsBox(item.quad, 4);
        if (!applyClips(clips, item.quad, &item.box)) {
            continue;
        }
        items.push_back(item);
        (*imageCount)++;
    }
}

static bool coveredByLaterText(const std::vector<PageItem>& items, size_t imageIndex) {
    const UserBox& image = items[imageIndex].box;
    float limit = boxArea(image) * kTextCoverShare;
    if (limit <= 0) {
        return false;
    }
    float covered = 0;
    for (size_t j = imageIndex + 1; j < items.size(); j++) {
        if (items[j].image) {
            continue;
        }
        UserBox overlap = items[j].box;
        if (!intersectBox(&overlap, image)) {
            continue;
        }
        covered += boxArea(overlap);
        if (covered >= limit) {
            return true;
        }
    }
    return false;
}

JNI_FUNC(jfloatArray, PdfiumCore, nativeGetPageImageRegions)(JNI_ARGS, jlong docPtr, jlong pagePtr) {
    DocumentFile *doc = reinterpret_cast<DocumentFile*>(docPtr);
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    if (doc == NULL || page == NULL) {
        return env->NewFloatArray(0);
    }
    std::vector<PageItem> items;
    size_t imageCount = 0;
    FS_MATRIX identity = {1, 0, 0, 1, 0, 0};
    std::vector<ClipPolygon> noClips;
    collectPageItems(page, NULL, identity, noClips, false, 0, items, &imageCount);
    std::vector<jfloat> values;
    for (size_t i = 0; i < items.size(); i++) {
        const PageItem& item = items[i];
        if (!item.image || coveredByLaterText(items, i)
                || hasTransparentPixels(doc->pdfDocument, page, item.object, item.matrix,
                                        item.topLevel ? &item.box : NULL)) {
            continue;
        }
        values.insert(values.end(), item.quad, item.quad + 8);
        values.push_back(item.box.left);
        values.push_back(item.box.bottom);
        values.push_back(item.box.right);
        values.push_back(item.box.top);
    }
    jfloatArray result = env->NewFloatArray(values.size());
    if (result != NULL && !values.empty()) {
        env->SetFloatArrayRegion(result, 0, values.size(), values.data());
    }
    return result;
}

static const int kObjectRegionMaxFormDepth = 8;
static const long kObjectRegionMaxVisits = 20000;
static const double kObjectRegionMaxMillis = 50.0;
static const int kObjectRegionMaxClipSegments = 4096;
static const long kObjectRegionMaxClipPoints = 200000;
static const double kObjectRegionKindImage = 1.0;
static const double kObjectRegionKindPath = 2.0;
static const int kRegionRenderMaxSide = 4096;
static const long kRegionRenderMaxPixels = 16000000;

struct RegionMatrix {
    double a;
    double b;
    double c;
    double d;
    double e;
    double f;
};

struct RegionBox {
    double left;
    double bottom;
    double right;
    double top;
};

struct ObjectRegionWalk {
    long visitsLeft;
    long clipPointsLeft;
    double deadlineMillis;
    bool stopped;
    std::vector<double> values;
};

static RegionMatrix regionMatrixFrom(const FS_MATRIX& m) {
    RegionMatrix result = {m.a, m.b, m.c, m.d, m.e, m.f};
    return result;
}

static RegionMatrix concatRegionMatrix(const RegionMatrix& inner, const RegionMatrix& outer) {
    RegionMatrix result;
    result.a = inner.a * outer.a + inner.b * outer.c;
    result.b = inner.a * outer.b + inner.b * outer.d;
    result.c = inner.c * outer.a + inner.d * outer.c;
    result.d = inner.c * outer.b + inner.d * outer.d;
    result.e = inner.e * outer.a + inner.f * outer.c + outer.e;
    result.f = inner.e * outer.b + inner.f * outer.d + outer.f;
    return result;
}

static RegionBox everywhereRegionBox() {
    RegionBox box = {-INFINITY, -INFINITY, INFINITY, INFINITY};
    return box;
}

static RegionBox emptyRegionBox() {
    RegionBox box = {INFINITY, INFINITY, -INFINITY, -INFINITY};
    return box;
}

static bool extendRegionBox(RegionBox* box, const RegionMatrix& m, double x, double y) {
    double pageX = m.a * x + m.c * y + m.e;
    double pageY = m.b * x + m.d * y + m.f;
    if (!isfinite(pageX) || !isfinite(pageY)) {
        return false;
    }
    box->left = std::min(box->left, pageX);
    box->bottom = std::min(box->bottom, pageY);
    box->right = std::max(box->right, pageX);
    box->top = std::max(box->top, pageY);
    return true;
}

static bool transformRegionBox(const RegionMatrix& m, double left, double bottom, double right, double top,
                               RegionBox* out) {
    RegionBox box = emptyRegionBox();
    if (!extendRegionBox(&box, m, left, bottom) || !extendRegionBox(&box, m, right, bottom)
            || !extendRegionBox(&box, m, right, top) || !extendRegionBox(&box, m, left, top)) {
        return false;
    }
    *out = box;
    return true;
}

static bool intersectRegionBox(RegionBox* box, const RegionBox& other) {
    box->left = std::max(box->left, other.left);
    box->bottom = std::max(box->bottom, other.bottom);
    box->right = std::min(box->right, other.right);
    box->top = std::min(box->top, other.top);
    return box->left < box->right && box->bottom < box->top;
}

static bool clipRegionStep(ObjectRegionWalk& walk, long points) {
    if (walk.stopped) {
        return false;
    }
    walk.clipPointsLeft -= points;
    if (walk.clipPointsLeft < 0 || monotonicMillis() > walk.deadlineMillis) {
        walk.stopped = true;
        return false;
    }
    return true;
}

static bool clipRegionBox(FPDF_PAGEOBJECT object, const RegionMatrix& toPage, RegionBox* clipBox,
                          ObjectRegionWalk& walk) {
    FPDF_CLIPPATH clip = FPDFPageObj_GetClipPath(object);
    if (clip == NULL) {
        return true;
    }
    int pathCount = FPDFClipPath_CountPaths(clip);
    for (int p = 0; p < pathCount; p++) {
        int segmentCount = FPDFClipPath_CountPathSegments(clip, p);
        bool readable = segmentCount > 0 && segmentCount <= kObjectRegionMaxClipSegments;
        if (!clipRegionStep(walk, readable ? 1 + segmentCount : 1)) {
            return false;
        }
        if (!readable) {
            continue;
        }
        RegionBox pathBox = emptyRegionBox();
        bool found = false;
        for (int s = 0; s < segmentCount; s++) {
            FPDF_PATHSEGMENT segment = FPDFClipPath_GetPathSegment(clip, p, s);
            float x;
            float y;
            if (segment == NULL || !FPDFPathSegment_GetPoint(segment, &x, &y)) {
                continue;
            }
            if (extendRegionBox(&pathBox, toPage, x, y)) {
                found = true;
            }
        }
        if (found && !intersectRegionBox(clipBox, pathBox)) {
            return false;
        }
    }
    return true;
}

static bool objectRegionStep(ObjectRegionWalk& walk) {
    if (walk.stopped) {
        return false;
    }
    if (walk.visitsLeft <= 0 || monotonicMillis() > walk.deadlineMillis) {
        walk.stopped = true;
        return false;
    }
    walk.visitsLeft--;
    return true;
}

static void collectObjectRegions(FPDF_PAGE page, FPDF_PAGEOBJECT form, const RegionMatrix& toPage,
                                 const RegionBox& inheritedClip, int depth, ObjectRegionWalk& walk) {
    int count = form == NULL ? FPDFPage_CountObjects(page) : FPDFFormObj_CountObjects(form);
    for (int i = 0; i < count; i++) {
        if (!objectRegionStep(walk)) {
            return;
        }
        FPDF_PAGEOBJECT object = form == NULL ? FPDFPage_GetObject(page, i)
                                              : FPDFFormObj_GetObject(form, (unsigned long)i);
        if (object == NULL) {
            continue;
        }
        int type = FPDFPageObj_GetType(object);
        if (type == FPDF_PAGEOBJ_FORM) {
            if (depth >= kObjectRegionMaxFormDepth) {
                continue;
            }
            FS_MATRIX matrix;
            if (!FPDFPageObj_GetMatrix(object, &matrix)) {
                continue;
            }
            RegionBox clip = inheritedClip;
            if (!clipRegionBox(object, toPage, &clip, walk)) {
                if (walk.stopped) {
                    return;
                }
                continue;
            }
            collectObjectRegions(page, object, concatRegionMatrix(regionMatrixFrom(matrix), toPage), clip,
                                 depth + 1, walk);
            continue;
        }
        double kind;
        if (type == FPDF_PAGEOBJ_IMAGE) {
            kind = kObjectRegionKindImage;
        } else if (type == FPDF_PAGEOBJ_PATH) {
            int fillMode = FPDF_FILLMODE_NONE;
            FPDF_BOOL stroke = 0;
            if (FPDFPath_GetDrawMode(object, &fillMode, &stroke) && fillMode == FPDF_FILLMODE_NONE && !stroke) {
                continue;
            }
            kind = kObjectRegionKindPath;
        } else {
            continue;
        }
        float left;
        float bottom;
        float right;
        float top;
        if (!FPDFPageObj_GetBounds(object, &left, &bottom, &right, &top)) {
            continue;
        }
        RegionBox box;
        if (!transformRegionBox(toPage, left, bottom, right, top, &box)) {
            continue;
        }
        RegionBox clip = inheritedClip;
        if (!clipRegionBox(object, toPage, &clip, walk)) {
            if (walk.stopped) {
                return;
            }
            continue;
        }
        if (!intersectRegionBox(&box, clip)) {
            continue;
        }
        walk.values.push_back(box.left);
        walk.values.push_back(box.bottom);
        walk.values.push_back(box.right);
        walk.values.push_back(box.top);
        walk.values.push_back(kind);
    }
}

static std::vector<double> pageObjectRegions(FPDF_PAGE page, bool* truncated) {
    ObjectRegionWalk walk;
    walk.visitsLeft = kObjectRegionMaxVisits;
    walk.clipPointsLeft = kObjectRegionMaxClipPoints;
    walk.deadlineMillis = monotonicMillis() + kObjectRegionMaxMillis;
    walk.stopped = false;
    if (page != NULL) {
        RegionMatrix identity = {1, 0, 0, 1, 0, 0};
        collectObjectRegions(page, NULL, identity, everywhereRegionBox(), 0, walk);
    }
    *truncated = walk.stopped;
    return walk.values;
}

JNI_FUNC(jdoubleArray, PdfiumCore, nativeGetPageObjectRegions)(JNI_ARGS, jlong pagePtr) {
    bool truncated = false;
    std::vector<double> values = pageObjectRegions(reinterpret_cast<FPDF_PAGE>(pagePtr), &truncated);
    values.push_back(truncated ? 1.0 : 0.0);
    jdoubleArray result = env->NewDoubleArray((jsize)values.size());
    if (result != NULL && !values.empty()) {
        env->SetDoubleArrayRegion(result, 0, (jsize)values.size(), values.data());
    }
    return result;
}

static bool pageToDeviceMatrix(FPDF_PAGE page, RegionMatrix* out) {
    FS_RECTF box;
    if (!FPDF_GetPageBoundingBox(page, &box)) {
        return false;
    }
    double height = FPDF_GetPageHeightF(page);
    if (!(height > 0)) {
        return false;
    }
    RegionMatrix m;
    switch (FPDFPage_GetRotation(page)) {
        case 0: {
            RegionMatrix value = {1, 0, 0, -1, -box.left, height + box.bottom};
            m = value;
            break;
        }
        case 1: {
            RegionMatrix value = {0, 1, 1, 0, -box.bottom, height - box.right};
            m = value;
            break;
        }
        case 2: {
            RegionMatrix value = {-1, 0, 0, 1, box.right, height - box.top};
            m = value;
            break;
        }
        case 3: {
            RegionMatrix value = {0, -1, -1, 0, box.top, height + box.left};
            m = value;
            break;
        }
        default:
            return false;
    }
    *out = m;
    return true;
}

static bool renderPageRegionToBitmap(FPDF_PAGE page, FPDF_BITMAP bitmap, int width, int height,
                                     double left, double bottom, double right, double top, int flags) {
    if (page == NULL || bitmap == NULL || width <= 0 || height <= 0 || width > kRegionRenderMaxSide
            || height > kRegionRenderMaxSide || (long)width * height > kRegionRenderMaxPixels
            || !(right > left) || !(top > bottom)) {
        return false;
    }
    RegionMatrix toDevice;
    RegionBox device;
    if (!pageToDeviceMatrix(page, &toDevice) || !transformRegionBox(toDevice, left, bottom, right, top, &device)) {
        return false;
    }
    double deviceWidth = device.right - device.left;
    double deviceHeight = device.top - device.bottom;
    if (!(deviceWidth > 0) || !(deviceHeight > 0)) {
        return false;
    }
    double scaleX = width / deviceWidth;
    double scaleY = height / deviceHeight;
    FS_MATRIX matrix;
    matrix.a = (float)scaleX;
    matrix.b = 0;
    matrix.c = 0;
    matrix.d = (float)scaleY;
    matrix.e = (float)(-device.left * scaleX);
    matrix.f = (float)(-device.bottom * scaleY);
    if (!isfinite(matrix.a) || !isfinite(matrix.d) || !isfinite(matrix.e) || !isfinite(matrix.f)) {
        return false;
    }
    FS_RECTF clipping;
    clipping.left = 0;
    clipping.top = 0;
    clipping.right = (float)width;
    clipping.bottom = (float)height;
    FPDFBitmap_FillRect(bitmap, 0, 0, width, height, 0xFFFFFFFF);
    FPDF_RenderPageBitmapWithMatrix(bitmap, page, &matrix, &clipping, flags);
    return true;
}

JNI_FUNC(jboolean, PdfiumCore, nativeRenderPageRegion)(JNI_ARGS, jlong pagePtr, jobject bitmap,
                                                       jdouble left, jdouble bottom, jdouble right, jdouble top) {
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    if (page == NULL || bitmap == NULL) {
        return JNI_FALSE;
    }
    AndroidBitmapInfo info;
    if (AndroidBitmap_getInfo(env, bitmap, &info) < 0 || info.format != ANDROID_BITMAP_FORMAT_RGBA_8888) {
        return JNI_FALSE;
    }
    void* pixels;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != 0) {
        return JNI_FALSE;
    }
    bool rendered = false;
    FPDF_BITMAP pdfBitmap = FPDFBitmap_CreateEx((int)info.width, (int)info.height, FPDFBitmap_BGRA, pixels,
                                                (int)info.stride);
    if (pdfBitmap != NULL) {
        rendered = renderPageRegionToBitmap(page, pdfBitmap, (int)info.width, (int)info.height,
                                            left, bottom, right, top, FPDF_REVERSE_BYTE_ORDER);
        FPDFBitmap_Destroy(pdfBitmap);
    }
    AndroidBitmap_unlockPixels(env, bitmap);
    return rendered ? JNI_TRUE : JNI_FALSE;
}

}//extern C
