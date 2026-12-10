#include "jni_shared.hpp"
#include <fpdf_structtree.h>
#include <map>

extern "C" { //For JNI support

static std::vector<jchar> utf8ToUtf16Lenient(const char* bytes, size_t length) {
    std::vector<jchar> out;
    out.reserve(length);
    const unsigned char* data = reinterpret_cast<const unsigned char*>(bytes);
    size_t i = 0;
    while (i < length) {
        unsigned int lead = data[i];
        unsigned int codePoint = 0;
        size_t extra = 0;
        unsigned int minimum = 0;
        if (lead < 0x80) {
            out.push_back(static_cast<jchar>(lead));
            i++;
            continue;
        } else if (lead >= 0xC2 && lead <= 0xDF) {
            codePoint = lead & 0x1F;
            extra = 1;
            minimum = 0x80;
        } else if (lead >= 0xE0 && lead <= 0xEF) {
            codePoint = lead & 0x0F;
            extra = 2;
            minimum = 0x800;
        } else if (lead >= 0xF0 && lead <= 0xF4) {
            codePoint = lead & 0x07;
            extra = 3;
            minimum = 0x10000;
        } else {
            out.push_back(static_cast<jchar>(0xFFFD));
            i++;
            continue;
        }
        bool valid = true;
        for (size_t k = 1; k <= extra; k++) {
            if (i + k >= length || (data[i + k] & 0xC0) != 0x80) {
                valid = false;
                break;
            }
            codePoint = (codePoint << 6) | (data[i + k] & 0x3F);
        }
        if (valid && (codePoint < minimum || codePoint > 0x10FFFF || (codePoint >= 0xD800 && codePoint <= 0xDFFF))) {
            valid = false;
        }
        if (!valid) {
            out.push_back(static_cast<jchar>(0xFFFD));
            i++;
            continue;
        }
        if (codePoint >= 0x10000) {
            codePoint -= 0x10000;
            out.push_back(static_cast<jchar>(0xD800 + (codePoint >> 10)));
            out.push_back(static_cast<jchar>(0xDC00 + (codePoint & 0x3FF)));
        } else {
            out.push_back(static_cast<jchar>(codePoint));
        }
        i += extra + 1;
    }
    return out;
}

static jstring utf8BytesToJString(JNIEnv* env, const std::string& bytes) {
    std::vector<jchar> chars = utf8ToUtf16Lenient(bytes.data(), bytes.size());
    if (chars.empty()) {
        return env->NewStringUTF("");
    }
    return env->NewString(chars.data(), static_cast<jsize>(chars.size()));
}

static jobjectArray charMetricsResult(JNIEnv* env,
                                      const std::vector<jdouble>& values,
                                      const std::vector<std::string>& fontNames) {
    jclass objectCls = env->FindClass("java/lang/Object");
    if (objectCls == NULL) {
        return NULL;
    }
    jclass stringCls = env->FindClass("java/lang/String");
    if (stringCls == NULL) {
        env->DeleteLocalRef(objectCls);
        return NULL;
    }
    jobjectArray result = NULL;
    jdoubleArray valueArray = NULL;
    jobjectArray nameArray = NULL;
    bool complete = false;
    do {
        result = env->NewObjectArray(2, objectCls, NULL);
        if (result == NULL) {
            break;
        }
        valueArray = env->NewDoubleArray(static_cast<jsize>(values.size()));
        if (valueArray == NULL) {
            break;
        }
        if (!values.empty()) {
            env->SetDoubleArrayRegion(valueArray, 0, static_cast<jsize>(values.size()), values.data());
            if (env->ExceptionCheck()) {
                break;
            }
        }
        nameArray = env->NewObjectArray(static_cast<jsize>(fontNames.size()), stringCls, NULL);
        if (nameArray == NULL) {
            break;
        }
        bool namesComplete = true;
        for (size_t i = 0; i < fontNames.size(); i++) {
            jstring name = utf8BytesToJString(env, fontNames[i]);
            if (name == NULL) {
                namesComplete = false;
                break;
            }
            env->SetObjectArrayElement(nameArray, static_cast<jsize>(i), name);
            env->DeleteLocalRef(name);
            if (env->ExceptionCheck()) {
                namesComplete = false;
                break;
            }
        }
        if (!namesComplete) {
            break;
        }
        env->SetObjectArrayElement(result, 0, valueArray);
        env->SetObjectArrayElement(result, 1, nameArray);
        if (env->ExceptionCheck()) {
            break;
        }
        complete = true;
    } while (false);
    if (nameArray != NULL) {
        env->DeleteLocalRef(nameArray);
    }
    if (valueArray != NULL) {
        env->DeleteLocalRef(valueArray);
    }
    env->DeleteLocalRef(stringCls);
    env->DeleteLocalRef(objectCls);
    if (!complete) {
        if (result != NULL) {
            env->DeleteLocalRef(result);
        }
        return NULL;
    }
    return result;
}

JNI_FUNC(jboolean, PdfiumCore, nativeCreateAnnotInPage)(JNI_ARGS,
    jlong pagePtr,
    jint left,
    jint right,
    jint top,
    jint bottom,
    jint dpi,
    jboolean hasPadding
) {
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);

    if (page == NULL || !FPDFAnnot_IsSupportedSubtype(FPDF_ANNOT_HIGHLIGHT)) return false;
    FPDF_ANNOTATION annot = FPDFPage_CreateAnnot(page, FPDF_ANNOT_HIGHLIGHT);
    if (annot == NULL) return false;

    setAnnotAsciiString(annot, "MJSearch", "1");

    int red = 255, green = 0, blue = 0, alpha = 255;
    //FPDFAnnot_SetColor(annot, FPDFANNOT_COLORTYPE_InteriorColor, red, green, blue, alpha);
    FPDFAnnot_SetColor(annot, FPDFANNOT_COLORTYPE_Color, red, green, blue, alpha);

    int padding = hasPadding ? 2 : 0;

    FS_RECTF rectF;
    rectF.left = left - padding;
    rectF.top = top + padding;
    rectF.right = right + padding;
    rectF.bottom = bottom - (padding + 1);   // increase it for bottom
    FPDFAnnot_SetRect(annot, &rectF);

    /*
       // FS_QUADPOINTSF
       leftTop 		p1
       rightTop	 	p2
       leftBottom	p3
       rightBottom	p4
    */
    FS_QUADPOINTSF quadpoints;

    quadpoints.x1 = rectF.left;
    quadpoints.y1 = rectF.top;

    quadpoints.x2 = rectF.right;
    quadpoints.y2 = rectF.top;

    quadpoints.x3 = rectF.left;
    quadpoints.y3 = rectF.bottom;

    quadpoints.x4 = rectF.right;
    quadpoints.y4 = rectF.bottom;

    FPDFAnnot_AppendAttachmentPoints(annot, & quadpoints);
    FPDFPage_CloseAnnot(annot);

    return true;
}

JNI_FUNC(jint, PdfiumCore, nativeClearSearchResultAnnot)(JNI_ARGS, jlong pagePtr, jint pageIndex) {
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    if (page == NULL) {
        return 0;
    }

    int removed = 0;
    int annotCount = FPDFPage_GetAnnotCount(page);
    for (int i = annotCount - 1; i >= 0; i--) {
        FPDF_ANNOTATION annot = FPDFPage_GetAnnot(page, i);
        if (annot == NULL) {
            continue;
        }
        bool isSearchAnnot = FPDFAnnot_GetSubtype(annot) == FPDF_ANNOT_HIGHLIGHT
                && !getAnnotWideString(annot, "MJSearch").empty();
        FPDFPage_CloseAnnot(annot);
        if (isSearchAnnot && FPDFPage_RemoveAnnot(page, i)) {
            removed++;
        }
    }

    return removed;
}

JNI_FUNC(jstring, PdfiumCore, nativeGetPageText)(JNI_ARGS, jlong pagePtr) {
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    FPDF_TEXTPAGE pageText = FPDFText_LoadPage(page);
    if (pageText == NULL) {
        return env->NewStringUTF("");
    }

    auto charCount = FPDFText_CountChars(pageText);
    if (charCount <= 0) {
        FPDFText_ClosePage(pageText);
        return env->NewStringUTF("");
    }
    jchar* str = (jchar*) malloc((charCount + 1) * sizeof(jchar));
    if (str == NULL) {
        FPDFText_ClosePage(pageText);
        return env->NewStringUTF("");
    }
    int length = FPDFText_GetText(pageText, 0, charCount, str);

    if (length > 0) {
        jstring result = env->NewString(str, length - 1);
        free(str);
        FPDFText_ClosePage(pageText);
        return result;
    }
    else {
        free(str);
        FPDFText_ClosePage(pageText);
        return env->NewStringUTF("");
    }
}

extern "C" FPDF_EXPORT size_t FPDF_CALLCONV
FPDFFont_GetFamilyName(FPDF_FONT font, char* buffer, size_t length);

JNI_FUNC(jobjectArray, PdfiumCore, nativeGetPageFonts)(JNI_ARGS, jlong pagePtr) {
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    jclass stringCls = env->FindClass("java/lang/String");
    if (page == NULL) {
        return env->NewObjectArray(0, stringCls, NULL);
    }

    std::set<std::string> entries;
    int objectCount = FPDFPage_CountObjects(page);
    for (int i = 0; i < objectCount; i++) {
        FPDF_PAGEOBJECT object = FPDFPage_GetObject(page, i);
        if (object == NULL || FPDFPageObj_GetType(object) != FPDF_PAGEOBJ_TEXT) {
            continue;
        }
        FPDF_FONT font = FPDFTextObj_GetFont(object);
        if (font == NULL) {
            continue;
        }
        size_t nameLength = FPDFFont_GetFamilyName(font, NULL, 0);
        if (nameLength == 0) {
            continue;
        }
        std::string name(nameLength, '\0');
        FPDFFont_GetFamilyName(font, &name[0], nameLength);
        while (!name.empty() && name[name.size() - 1] == '\0') {
            name.resize(name.size() - 1);
        }
        if (name.empty()) {
            continue;
        }
        int embedded = FPDFFont_GetIsEmbedded(font);
        entries.insert(name + "\t" + (embedded == 1 ? "1" : "0"));
    }

    jobjectArray result = env->NewObjectArray((jsize) entries.size(), stringCls, NULL);
    if (result == NULL) {
        return NULL;
    }
    jsize index = 0;
    for (std::set<std::string>::iterator it = entries.begin(); it != entries.end(); ++it) {
        jstring entry = env->NewStringUTF(it->c_str());
        env->SetObjectArrayElement(result, index++, entry);
        env->DeleteLocalRef(entry);
    }
    return result;
}

static jobjectArray textPageBounds(JNIEnv *env, jclass rectCls, FPDF_TEXTPAGE pageText, int start, int count) {
    int charStart = -1;
    for (int textIndex = start; textIndex < start + count && charStart < 0; ++textIndex) {
        charStart = FPDFText_GetCharIndexFromTextIndex(pageText, textIndex);
    }
    int charLast = -1;
    for (int textIndex = start + count - 1; textIndex >= start && charLast < 0; --textIndex) {
        charLast = FPDFText_GetCharIndexFromTextIndex(pageText, textIndex);
    }
    if (charStart < 0 || charLast < charStart) {
        return env->NewObjectArray(0, rectCls, 0);
    }

    int rectsCount = FPDFText_CountRects(pageText, charStart, charLast - charStart + 1);
    if (rectsCount < 0) {
        return env->NewObjectArray(0, rectCls, 0);
    }
    jmethodID constructorID = env->GetMethodID(rectCls, "<init>", "(IIII)V");
    jobjectArray array = env->NewObjectArray(rectsCount, rectCls, 0);
    if (array == NULL) {
        return NULL;
    }

    for (int i = 0; i < rectsCount; ++i) {
        double left = -1, top = -1, right = -1, bottom = -1;
        FPDFText_GetRect(pageText, i, &left, &top, &right, &bottom);
        jobject sizeObj = env->NewObject(
            rectCls, constructorID,
            (int) floor(left), (int) ceil(top), (int) floor(right), (int) ceil(bottom)
        );
        env->SetObjectArrayElement(array, i, sizeObj);
        env->DeleteLocalRef(sizeObj);
    }
    return array;
}

JNI_FUNC(jobjectArray, PdfiumCore, nativeGetPageTextBounds)(JNI_ARGS, jlong pagePtr, jint start, jint count) {
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    jclass rectCls = env->FindClass("android/graphics/Rect");
    FPDF_TEXTPAGE pageText = FPDFText_LoadPage(page);
    if (pageText == NULL) {
        return env->NewObjectArray(0, rectCls, 0);
    }
    jobjectArray array = textPageBounds(env, rectCls, pageText, start, count);
    FPDFText_ClosePage(pageText);
    return array;
}

JNI_FUNC(jobjectArray, PdfiumCore, nativeGetPageTextBoundsList)(JNI_ARGS, jlong pagePtr, jintArray starts, jintArray counts) {
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    jclass rectCls = env->FindClass("android/graphics/Rect");
    jclass rectArrayCls = env->FindClass("[Landroid/graphics/Rect;");
    jsize size = env->GetArrayLength(starts);
    if (env->GetArrayLength(counts) != size) {
        return NULL;
    }
    std::vector<jint> startValues(size);
    std::vector<jint> countValues(size);
    if (size > 0) {
        env->GetIntArrayRegion(starts, 0, size, startValues.data());
        env->GetIntArrayRegion(counts, 0, size, countValues.data());
    }
    jobjectArray result = env->NewObjectArray(size, rectArrayCls, NULL);
    if (result == NULL) {
        return NULL;
    }

    FPDF_TEXTPAGE pageText = FPDFText_LoadPage(page);
    for (jsize i = 0; i < size; ++i) {
        jobjectArray bounds = pageText == NULL
            ? env->NewObjectArray(0, rectCls, 0)
            : textPageBounds(env, rectCls, pageText, startValues[i], countValues[i]);
        if (bounds == NULL) {
            result = NULL;
            break;
        }
        env->SetObjectArrayElement(result, i, bounds);
        env->DeleteLocalRef(bounds);
    }
    if (pageText != NULL) {
        FPDFText_ClosePage(pageText);
    }
    return result;
}

JNI_FUNC(jlong, PdfiumCore, nativeLoadTextPage)(JNI_ARGS, jlong pagePtr) {
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    if (page == NULL) {
        return 0;
    }

    FPDF_TEXTPAGE textPage = FPDFText_LoadPage(page);
    return reinterpret_cast<jlong>(textPage);
}

JNI_FUNC(void, PdfiumCore, nativeCloseTextPage)(JNI_ARGS, jlong textPagePtr) {
    FPDF_TEXTPAGE textPage = reinterpret_cast<FPDF_TEXTPAGE>(textPagePtr);
    if (textPage != NULL) {
        FPDFText_ClosePage(textPage);
    }
}

JNI_FUNC(jint, PdfiumCore, nativeTextCountChars)(JNI_ARGS, jlong textPagePtr) {
    FPDF_TEXTPAGE textPage = reinterpret_cast<FPDF_TEXTPAGE>(textPagePtr);
    if (textPage == NULL) {
        return -1;
    }
    return FPDFText_CountChars(textPage);
}

JNI_FUNC(jint, PdfiumCore, nativeCharIndexAtPos)(JNI_ARGS, jlong textPagePtr,
    jdouble x,
    jdouble y,
    jdouble xTolerance,
    jdouble yTolerance
) {
    FPDF_TEXTPAGE textPage = reinterpret_cast<FPDF_TEXTPAGE>(textPagePtr);
    if (textPage == NULL) {
        return -1;
    }
    return FPDFText_GetCharIndexAtPos(textPage, x, y, xTolerance, yTolerance);
}

JNI_FUNC(jboolean, PdfiumCore, nativeLooseCharBox)(JNI_ARGS, jlong textPagePtr,
    jint index,
    jfloatArray out4
) {
    FPDF_TEXTPAGE textPage = reinterpret_cast<FPDF_TEXTPAGE>(textPagePtr);
    if (textPage == NULL || out4 == NULL || env->GetArrayLength(out4) < 4) {
        return false;
    }

    FS_RECTF rect;
    if (!FPDFText_GetLooseCharBox(textPage, index, &rect)) {
        return false;
    }

    jfloat values[4] = {
        static_cast<jfloat>(rect.left),
        static_cast<jfloat>(rect.bottom),
        static_cast<jfloat>(rect.right),
        static_cast<jfloat>(rect.top)
    };
    env->SetFloatArrayRegion(out4, 0, 4, values);
    return true;
}

JNI_FUNC(jboolean, PdfiumCore, nativeTightCharBox)(JNI_ARGS, jlong textPagePtr,
    jint index,
    jfloatArray out4
) {
    FPDF_TEXTPAGE textPage = reinterpret_cast<FPDF_TEXTPAGE>(textPagePtr);
    if (textPage == NULL || out4 == NULL || env->GetArrayLength(out4) < 4) {
        return false;
    }

    double left = 0, right = 0, bottom = 0, top = 0;
    if (!FPDFText_GetCharBox(textPage, index, &left, &right, &bottom, &top)) {
        return false;
    }

    jfloat values[4] = {
        static_cast<jfloat>(left),
        static_cast<jfloat>(bottom),
        static_cast<jfloat>(right),
        static_cast<jfloat>(top)
    };
    env->SetFloatArrayRegion(out4, 0, 4, values);
    return true;
}

JNI_FUNC(jfloatArray, PdfiumCore, nativeTextGetRects)(JNI_ARGS, jlong textPagePtr,
    jint start,
    jint count
) {
    FPDF_TEXTPAGE textPage = reinterpret_cast<FPDF_TEXTPAGE>(textPagePtr);
    if (textPage == NULL || count <= 0) {
        return env->NewFloatArray(0);
    }

    int rectCount = FPDFText_CountRects(textPage, start, count);
    if (rectCount <= 0) {
        return env->NewFloatArray(0);
    }

    std::vector<jfloat> values;
    values.reserve(rectCount * 4);
    for (int i = 0; i < rectCount; i++) {
        double left = 0, top = 0, right = 0, bottom = 0;
        if (!FPDFText_GetRect(textPage, i, &left, &top, &right, &bottom)) {
            continue;
        }
        values.push_back(static_cast<jfloat>(left));
        values.push_back(static_cast<jfloat>(bottom));
        values.push_back(static_cast<jfloat>(right));
        values.push_back(static_cast<jfloat>(top));
    }

    jfloatArray result = env->NewFloatArray(values.size());
    if (result != NULL && !values.empty()) {
        env->SetFloatArrayRegion(result, 0, values.size(), values.data());
    }
    return result;
}

extern "C" FPDF_EXPORT FPDF_PAGEOBJECT FPDF_CALLCONV
FPDFText_GetTextObject(FPDF_TEXTPAGE text_page, int index);

extern "C" FPDF_EXPORT int FPDF_CALLCONV
FPDFPageObj_GetMarkedContentID(FPDF_PAGEOBJECT page_object);

extern "C" FPDF_EXPORT int FPDF_CALLCONV
FPDF_StructElement_GetChildMarkedContentID(FPDF_STRUCTELEMENT struct_element, int index);

static const int HEADING_TAG_MAX_DEPTH = 64;
static const long HEADING_TAG_MAX_STEPS = 1000000;
static const double HEADING_TAG_MAX_MILLIS = 100.0;

struct HeadingTagWalk {
    std::map<int, int> levelByMarkedContentId;
    std::set<FPDF_STRUCTELEMENT> visited;
    long stepsLeft;
    double deadline;
    bool failed;
};

static bool headingTagStep(HeadingTagWalk& walk) {
    if (walk.failed) {
        return false;
    }
    walk.stepsLeft--;
    if (walk.stepsLeft < 0 || ((walk.stepsLeft & 0x3F) == 0 && monotonicMillis() > walk.deadline)) {
        walk.failed = true;
        return false;
    }
    return true;
}

static int structElementHeadingLevel(FPDF_STRUCTELEMENT element) {
    unsigned char type[8];
    memset(type, 0, sizeof(type));
    unsigned long length = FPDF_StructElement_GetType(element, type, sizeof(type));
    if (length != 4 && length != 6) {
        return 0;
    }
    unsigned int first = type[0] | (type[1] << 8);
    unsigned int second = type[2] | (type[3] << 8);
    if (first != 'H') {
        return 0;
    }
    if (length == 4) {
        return second == 0 ? 1 : 0;
    }
    unsigned int terminator = type[4] | (type[5] << 8);
    if (terminator != 0 || second < '1' || second > '6') {
        return 0;
    }
    return static_cast<int>(second - '0');
}

static void addHeadingMarkedContentId(HeadingTagWalk& walk, int markedContentId, int level) {
    if (markedContentId >= 0) {
        walk.levelByMarkedContentId.insert(std::make_pair(markedContentId, level));
    }
}

static void collectHeadingMarkedContent(HeadingTagWalk& walk, FPDF_STRUCTELEMENT element, int level, int depth) {
    if (depth > HEADING_TAG_MAX_DEPTH || !headingTagStep(walk)) {
        return;
    }
    if (!walk.visited.insert(element).second) {
        return;
    }
    int children = FPDF_StructElement_CountChildren(element);
    for (int i = 0; i < children; i++) {
        if (!headingTagStep(walk)) {
            return;
        }
        FPDF_STRUCTELEMENT child = FPDF_StructElement_GetChildAtIndex(element, i);
        if (child != NULL) {
            collectHeadingMarkedContent(walk, child, level, depth + 1);
        } else {
            addHeadingMarkedContentId(walk, FPDF_StructElement_GetChildMarkedContentID(element, i), level);
        }
    }
}

static void findHeadingElements(HeadingTagWalk& walk, FPDF_STRUCTELEMENT element, int depth) {
    if (depth > HEADING_TAG_MAX_DEPTH || !headingTagStep(walk)) {
        return;
    }
    int level = structElementHeadingLevel(element);
    if (level > 0) {
        collectHeadingMarkedContent(walk, element, level, depth);
        return;
    }
    if (!walk.visited.insert(element).second) {
        return;
    }
    int children = FPDF_StructElement_CountChildren(element);
    for (int i = 0; i < children; i++) {
        if (!headingTagStep(walk)) {
            return;
        }
        FPDF_STRUCTELEMENT child = FPDF_StructElement_GetChildAtIndex(element, i);
        if (child != NULL) {
            findHeadingElements(walk, child, depth + 1);
        }
    }
}

static std::vector<int> headingTagLevels(FPDF_PAGE page, FPDF_TEXTPAGE textPage, int start, int count) {
    std::vector<int> levels(count > 0 ? static_cast<size_t>(count) : 0, 0);
    if (page == NULL || textPage == NULL || count <= 0) {
        return levels;
    }
    FPDF_STRUCTTREE tree = FPDF_StructTree_GetForPage(page);
    if (tree == NULL) {
        return levels;
    }
    HeadingTagWalk walk;
    walk.stepsLeft = HEADING_TAG_MAX_STEPS;
    walk.deadline = monotonicMillis() + HEADING_TAG_MAX_MILLIS;
    walk.failed = false;
    int roots = FPDF_StructTree_CountChildren(tree);
    for (int i = 0; i < roots; i++) {
        if (!headingTagStep(walk)) {
            break;
        }
        FPDF_STRUCTELEMENT element = FPDF_StructTree_GetChildAtIndex(tree, i);
        if (element != NULL) {
            findHeadingElements(walk, element, 0);
        }
    }
    FPDF_StructTree_Close(tree);
    if (walk.failed || walk.levelByMarkedContentId.empty()) {
        return levels;
    }
    std::set<FPDF_PAGEOBJECT> pageTextObjects;
    int pageObjectCount = FPDFPage_CountObjects(page);
    for (int i = 0; i < pageObjectCount; i++) {
        if (!headingTagStep(walk)) {
            return levels;
        }
        FPDF_PAGEOBJECT object = FPDFPage_GetObject(page, i);
        if (object != NULL && FPDFPageObj_GetType(object) == FPDF_PAGEOBJ_TEXT) {
            pageTextObjects.insert(object);
        }
    }
    FPDF_PAGEOBJECT lastObject = NULL;
    int lastLevel = 0;
    for (int k = 0; k < count; k++) {
        FPDF_PAGEOBJECT object = FPDFText_GetTextObject(textPage, start + k);
        if (object == NULL) {
            continue;
        }
        if (object != lastObject) {
            lastObject = object;
            lastLevel = 0;
            bool pageLevel = pageTextObjects.find(object) != pageTextObjects.end();
            int markedContentId = pageLevel ? FPDFPageObj_GetMarkedContentID(object) : -1;
            if (markedContentId >= 0) {
                std::map<int, int>::const_iterator found = walk.levelByMarkedContentId.find(markedContentId);
                if (found != walk.levelByMarkedContentId.end()) {
                    lastLevel = found->second;
                }
            }
        }
        levels[k] = lastLevel;
    }
    return levels;
}

JNI_FUNC(jobjectArray, PdfiumCore, nativeTextCharMetrics)(JNI_ARGS, jlong pagePtr,
    jlong textPagePtr,
    jint start,
    jint count
) {
    std::vector<jdouble> values;
    std::vector<std::string> fontNames;
    FPDF_TEXTPAGE textPage = reinterpret_cast<FPDF_TEXTPAGE>(textPagePtr);
    if (textPage == NULL || count <= 0) {
        return charMetricsResult(env, values, fontNames);
    }

    int charCount = FPDFText_CountChars(textPage);
    if (charCount <= 0) {
        return charMetricsResult(env, values, fontNames);
    }
    if (start < 0) {
        start = 0;
    }
    if (start >= charCount) {
        return charMetricsResult(env, values, fontNames);
    }

    int available = charCount - start;
    int safeCount = count < available ? count : available;
    if (safeCount <= 0) {
        return charMetricsResult(env, values, fontNames);
    }

    const unsigned long maxFontNameBytes = 4096;
    std::map<std::string, int> fontNameIndexes;
    std::string lastFontName;
    int lastFontNameIndex = -1;
    std::vector<char> largeFontName;
    std::vector<int> headingLevels = headingTagLevels(reinterpret_cast<FPDF_PAGE>(pagePtr), textPage, start, safeCount);
    values.reserve(static_cast<size_t>(safeCount) * 12);
    for (int k = 0; k < safeCount; k++) {
        int i = start + k;
        double left = 0, bottom = 0, right = 0, top = 0;
        FS_RECTF looseRect;
        if (FPDFText_GetLooseCharBox(textPage, i, &looseRect)) {
            left = looseRect.left;
            bottom = looseRect.bottom;
            right = looseRect.right;
            top = looseRect.top;
        } else if (!FPDFText_GetCharBox(textPage, i, &left, &right, &bottom, &top)) {
            left = bottom = right = top = 0;
        }

        int fontFlags = -1;
        int fontNameIndex = -1;
        char fontName[256];
        unsigned long fontNameLength = FPDFText_GetFontInfo(textPage, i, fontName, sizeof(fontName), &fontFlags);
        const char* fontNameBytes = NULL;
        if (fontNameLength == 0) {
            fontFlags = -1;
        } else if (fontNameLength <= sizeof(fontName)) {
            fontNameBytes = fontName;
        } else if (fontNameLength <= maxFontNameBytes) {
            largeFontName.assign(fontNameLength, '\0');
            unsigned long copied = FPDFText_GetFontInfo(textPage, i, largeFontName.data(), fontNameLength, &fontFlags);
            if (copied == fontNameLength) {
                fontNameBytes = largeFontName.data();
            }
        }
        if (fontNameBytes != NULL && fontNameLength > 1) {
            size_t nameBytes = strnlen(fontNameBytes, fontNameLength - 1);
            if (nameBytes > 0) {
                if (lastFontNameIndex >= 0
                        && lastFontName.size() == nameBytes
                        && memcmp(lastFontName.data(), fontNameBytes, nameBytes) == 0) {
                    fontNameIndex = lastFontNameIndex;
                } else {
                    std::string name(fontNameBytes, nameBytes);
                    std::map<std::string, int>::iterator found = fontNameIndexes.find(name);
                    if (found != fontNameIndexes.end()) {
                        fontNameIndex = found->second;
                    } else {
                        fontNameIndex = static_cast<int>(fontNames.size());
                        fontNameIndexes[name] = fontNameIndex;
                        fontNames.push_back(name);
                    }
                    lastFontName = name;
                    lastFontNameIndex = fontNameIndex;
                }
            }
        }

        double fontSize = FPDFText_GetFontSize(textPage, i);
        double effectiveFontSize = 0;
        FS_MATRIX matrix;
        if (FPDFText_GetMatrix(textPage, i, &matrix)) {
            double verticalScale = sqrt(static_cast<double>(matrix.c) * matrix.c
                + static_cast<double>(matrix.d) * matrix.d);
            effectiveFontSize = fabs(fontSize * verticalScale);
            if (!isfinite(effectiveFontSize)) {
                effectiveFontSize = 0;
            }
        }

        values.push_back(left);
        values.push_back(bottom);
        values.push_back(right);
        values.push_back(top);
        values.push_back(fontSize);
        values.push_back(static_cast<jdouble>(FPDFText_GetFontWeight(textPage, i)));
        values.push_back(static_cast<jdouble>(FPDFText_GetUnicode(textPage, i)));
        values.push_back(static_cast<jdouble>(FPDFText_GetCharAngle(textPage, i)));
        values.push_back(static_cast<jdouble>(fontFlags));
        values.push_back(effectiveFontSize);
        values.push_back(static_cast<jdouble>(fontNameIndex));
        values.push_back(static_cast<jdouble>(headingLevels[k]));
    }

    return charMetricsResult(env, values, fontNames);
}

JNI_FUNC(jint, PdfiumCore, nativeCharUnicode)(JNI_ARGS, jlong textPagePtr, jint index) {
    FPDF_TEXTPAGE textPage = reinterpret_cast<FPDF_TEXTPAGE>(textPagePtr);
    if (textPage == NULL) {
        return 0;
    }
    return static_cast<jint>(FPDFText_GetUnicode(textPage, index));
}

JNI_FUNC(jstring, PdfiumCore, nativeTextRange)(JNI_ARGS, jlong textPagePtr,
    jint start,
    jint count
) {
    FPDF_TEXTPAGE textPage = reinterpret_cast<FPDF_TEXTPAGE>(textPagePtr);
    if (textPage == NULL || count <= 0) {
        return env->NewStringUTF("");
    }

    int charCount = FPDFText_CountChars(textPage);
    if (charCount <= 0) {
        return env->NewStringUTF("");
    }
    if (start < 0) {
        start = 0;
    }
    if (start >= charCount) {
        return env->NewStringUTF("");
    }

    int available = charCount - start;
    int safeCount = count < available ? count : available;
    if (safeCount <= 0) {
        return env->NewStringUTF("");
    }

    jchar *str = (jchar *) malloc((safeCount + 1) * sizeof(jchar));
    if (str == NULL) {
        return env->NewStringUTF("");
    }

    int len = FPDFText_GetText(textPage, start, safeCount, str);
    if (len <= 0) {
        free(str);
        return env->NewStringUTF("");
    }

    jstring result = env->NewString(str, len - 1);
    free(str);
    return result;
}

}//extern C
