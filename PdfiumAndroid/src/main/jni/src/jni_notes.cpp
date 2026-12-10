#include "jni_shared.hpp"

extern "C" { //For JNI support

static bool getNoteAnnotationColor(FPDF_ANNOTATION annot,
                                   unsigned int* red,
                                   unsigned int* green,
                                   unsigned int* blue) {
    if (getAnnotStoredColor(annot, red, green, blue)) {
        return true;
    }
    unsigned int alpha = 255;
    if (FPDFAnnot_GetColor(annot, FPDFANNOT_COLORTYPE_Color, red, green, blue, &alpha)) {
        return true;
    }
    int objectCount = FPDFAnnot_GetObjectCount(annot);
    for (int i = 0; i < objectCount; i++) {
        FPDF_PAGEOBJECT object = FPDFAnnot_GetObject(annot, i);
        if (object == NULL || FPDFPageObj_GetType(object) != FPDF_PAGEOBJ_PATH) {
            continue;
        }
        int fillMode = FPDF_FILLMODE_NONE;
        FPDF_BOOL stroke = false;
        if (!FPDFPath_GetDrawMode(object, &fillMode, &stroke)) {
            continue;
        }
        unsigned int objectAlpha = 0;
        if (fillMode != FPDF_FILLMODE_NONE
                && FPDFPageObj_GetFillColor(object, red, green, blue, &objectAlpha) && objectAlpha > 0) {
            return true;
        }
        if (stroke && FPDFPageObj_GetStrokeColor(object, red, green, blue, &objectAlpha) && objectAlpha > 0) {
            return true;
        }
    }
    return false;
}

static bool isNeverListedSubtype(FPDF_ANNOTATION_SUBTYPE subtype) {
    return subtype == FPDF_ANNOT_POPUP || subtype == FPDF_ANNOT_WIDGET || subtype == FPDF_ANNOT_LINK
            || subtype == FPDF_ANNOT_UNKNOWN;
}

static bool isListedNoteAnnotation(FPDF_ANNOTATION annot) {
    FPDF_ANNOTATION_SUBTYPE subtype = FPDFAnnot_GetSubtype(annot);
    if ((FPDFAnnot_GetFlags(annot) & FPDF_ANNOT_FLAG_HIDDEN) != 0) {
        return false;
    }
    if (subtype == FPDF_ANNOT_TEXT) {
        return true;
    }
    if (subtype == FPDF_ANNOT_HIGHLIGHT || isNeverListedSubtype(subtype)) {
        return false;
    }
    if (!getAnnotWideString(annot, "MJSearch").empty() || !getAnnotWideString(annot, "MJGroup").empty()) {
        return false;
    }
    return !getAnnotWideString(annot, "Contents").empty();
}

static bool isBlankText(const std::vector<FPDF_WCHAR>& text) {
    for (FPDF_WCHAR unit : text) {
        bool whitespace = (unit >= 0x0009 && unit <= 0x000D) || (unit >= 0x001C && unit <= 0x0020)
                || unit == 0x00A0 || unit == 0x1680 || (unit >= 0x2000 && unit <= 0x200A)
                || unit == 0x2028 || unit == 0x2029 || unit == 0x202F || unit == 0x205F || unit == 0x3000;
        if (!whitespace) {
            return false;
        }
    }
    return true;
}

static bool isFirstListedHighlightOfItsGroup(FPDF_ANNOTATION annot, std::set<std::vector<FPDF_WCHAR>>& seenGroups) {
    FS_RECTF rect;
    if (!isListedHighlightAnnotation(annot) || !FPDFAnnot_GetRect(annot, &rect)) {
        return false;
    }
    std::vector<FPDF_WCHAR> group = getAnnotWideString(annot, "MJGroup");
    return group.empty() || seenGroups.insert(group).second;
}

static bool isListedNoteWithBounds(FPDF_ANNOTATION annot) {
    FS_RECTF rect;
    return isListedNoteAnnotation(annot) && FPDFAnnot_GetRect(annot, &rect);
}

static bool pageHasListedNote(FPDF_PAGE page) {
    std::set<std::vector<FPDF_WCHAR>> seenGroups;
    int annotCount = FPDFPage_GetAnnotCount(page);
    for (int i = 0; i < annotCount; i++) {
        FPDF_ANNOTATION annot = FPDFPage_GetAnnot(page, i);
        if (annot == NULL) {
            continue;
        }
        bool listed = isFirstListedHighlightOfItsGroup(annot, seenGroups);
        listed = isListedNoteWithBounds(annot) || listed;
        bool found = listed && !isBlankText(getAnnotWideString(annot, "Contents"));
        FPDFPage_CloseAnnot(annot);
        if (found) {
            return true;
        }
    }
    return false;
}

FPDF_PAGE FPDF_LoadPageWithoutContent(FPDF_DOCUMENT document, int page_index) __attribute__((weak));

JNI_FUNC(jboolean, PdfiumCore, nativeReadsNotesWithoutPageContent)(JNI_ARGS) {
    return FPDF_LoadPageWithoutContent != NULL;
}

JNI_FUNC(jint, PdfiumCore, nativeFirstPageWithNote)(JNI_ARGS, jlong docPtr, jint fromPage, jint toPage) {
    DocumentFile *doc = reinterpret_cast<DocumentFile*>(docPtr);
    if (doc == NULL || doc->pdfDocument == NULL) {
        return -1;
    }
    FPDF_DOCUMENT pdfDoc = doc->pdfDocument;
    static bool fallbackLogged = false;
    if (FPDF_LoadPageWithoutContent == NULL && !fallbackLogged) {
        fallbackLogged = true;
        LOGE("FPDF_LoadPageWithoutContent is missing from this pdfium build, the notes search parses page content");
    }
    int pageCount = FPDF_GetPageCount(pdfDoc);
    int end = toPage < pageCount ? toPage : pageCount;
    for (int i = fromPage < 0 ? 0 : fromPage; i < end; i++) {
        FPDF_PAGE page = FPDF_LoadPageWithoutContent != NULL
                ? FPDF_LoadPageWithoutContent(pdfDoc, i)
                : FPDF_LoadPage(pdfDoc, i);
        if (page == NULL) {
            continue;
        }
        bool found = pageHasListedNote(page);
        FPDF_ClosePage(page);
        if (found) {
            return i;
        }
    }
    return -1;
}

static bool mayBeListedAnnotation(FPDF_ANNOTATION annot) {
    if (annot == NULL) {
        return true;
    }
    FPDF_ANNOTATION_SUBTYPE subtype = FPDFAnnot_GetSubtype(annot);
    if (subtype == FPDF_ANNOT_HIGHLIGHT || subtype == FPDF_ANNOT_UNDERLINE || subtype == FPDF_ANNOT_TEXT) {
        return true;
    }
    if (isNeverListedSubtype(subtype)) {
        return false;
    }
    return !getAnnotWideString(annot, "Contents").empty();
}

JNI_FUNC(jboolean, PdfiumCore, nativePageMayHoldListedAnnotations)(JNI_ARGS, jlong docPtr, jint pageIndex) {
    DocumentFile *doc = reinterpret_cast<DocumentFile*>(docPtr);
    if (doc == NULL || doc->pdfDocument == NULL || FPDF_LoadPageWithoutContent == NULL) {
        return JNI_TRUE;
    }
    FPDF_PAGE page = FPDF_LoadPageWithoutContent(doc->pdfDocument, pageIndex);
    if (page == NULL) {
        return JNI_TRUE;
    }
    bool mayHold = false;
    int annotCount = FPDFPage_GetAnnotCount(page);
    for (int i = 0; i < annotCount && !mayHold; i++) {
        FPDF_ANNOTATION annot = FPDFPage_GetAnnot(page, i);
        mayHold = mayBeListedAnnotation(annot);
        if (annot != NULL) {
            FPDFPage_CloseAnnot(annot);
        }
    }
    FPDF_ClosePage(page);
    return mayHold ? JNI_TRUE : JNI_FALSE;
}

static bool isEditableNoteAnnotation(FPDF_ANNOTATION annot, const std::vector<FPDF_WCHAR>& group) {
    if (annot == NULL || FPDFAnnot_GetSubtype(annot) != FPDF_ANNOT_TEXT) {
        return false;
    }
    if (group.empty()) {
        return true;
    }
    return wideEquals(getAnnotWideString(annot, "MJGroup"), group);
}

static int findNoteAnnotIndex(FPDF_PAGE page, jint annotIndex, const std::vector<FPDF_WCHAR>& group) {
    int annotCount = FPDFPage_GetAnnotCount(page);
    if (group.empty()) {
        if (annotIndex < 0 || annotIndex >= annotCount) {
            return -1;
        }
        FPDF_ANNOTATION annot = FPDFPage_GetAnnot(page, annotIndex);
        bool matches = isEditableNoteAnnotation(annot, group);
        if (annot != NULL) {
            FPDFPage_CloseAnnot(annot);
        }
        return matches ? annotIndex : -1;
    }
    for (int i = 0; i < annotCount; i++) {
        FPDF_ANNOTATION annot = FPDFPage_GetAnnot(page, i);
        if (annot == NULL) {
            continue;
        }
        bool matches = isEditableNoteAnnotation(annot, group);
        FPDFPage_CloseAnnot(annot);
        if (matches) {
            return i;
        }
    }
    return -1;
}

static void appendPoint(std::string& stream, float x, float y, const char* op) {
    char buffer[64];
    snprintf(buffer, sizeof(buffer), "%.3f %.3f %s\n", x, y, op);
    stream += buffer;
}

static void appendColor(std::string& stream, float red, float green, float blue, const char* op) {
    char buffer[64];
    snprintf(buffer, sizeof(buffer), "%.3f %.3f %.3f %s\n", red, green, blue, op);
    stream += buffer;
}

static void appendWidth(std::string& stream, float width) {
    char buffer[32];
    snprintf(buffer, sizeof(buffer), "%.3f w\n", width);
    stream += buffer;
}

static std::string buildNoteAppearance(FS_RECTF rect, unsigned int red, unsigned int green, unsigned int blue) {
    float size = fmin(rect.right - rect.left, rect.top - rect.bottom);
    float left = rect.left;
    float bottom = rect.bottom;
    float right = left + size;
    float top = bottom + size;
    float inset = size * 0.08f;
    float fold = size * 0.3f;
    float fillRed = red / 255.0f;
    float fillGreen = green / 255.0f;
    float fillBlue = blue / 255.0f;
    float edgeRed = fillRed * 0.55f;
    float edgeGreen = fillGreen * 0.55f;
    float edgeBlue = fillBlue * 0.55f;

    std::string stream;
    stream += "q\n1 j\n1 J\n";
    appendWidth(stream, size * 0.06f);
    appendColor(stream, fillRed, fillGreen, fillBlue, "rg");
    appendColor(stream, edgeRed, edgeGreen, edgeBlue, "RG");
    appendPoint(stream, left + inset, top - inset, "m");
    appendPoint(stream, right - inset, top - inset, "l");
    appendPoint(stream, right - inset, bottom + inset + fold, "l");
    appendPoint(stream, right - inset - fold, bottom + inset, "l");
    appendPoint(stream, left + inset, bottom + inset, "l");
    stream += "b\n";
    appendColor(stream, fillRed * 0.8f, fillGreen * 0.8f, fillBlue * 0.8f, "rg");
    appendPoint(stream, right - inset, bottom + inset + fold, "m");
    appendPoint(stream, right - inset - fold, bottom + inset + fold, "l");
    appendPoint(stream, right - inset - fold, bottom + inset, "l");
    stream += "b\n";
    appendWidth(stream, size * 0.05f);
    float lineLeft = left + inset + size * 0.14f;
    float lineRight = right - inset - size * 0.14f;
    for (int i = 0; i < 3; i++) {
        float y = top - inset - size * (0.22f + 0.17f * i);
        float end = i == 2 ? lineLeft + (lineRight - lineLeft) * 0.45f : lineRight;
        appendPoint(stream, lineLeft, y, "m");
        appendPoint(stream, end, y, "l");
        stream += "S\n";
    }
    stream += "Q\n";
    return stream;
}

static bool setNoteAppearance(FPDF_ANNOTATION annot, unsigned int red, unsigned int green, unsigned int blue) {
    FS_RECTF rect;
    if (!FPDFAnnot_GetRect(annot, &rect)) {
        return false;
    }
    std::string appearance = buildNoteAppearance(normalizedRect(rect), red, green, blue);
    std::vector<FPDF_WCHAR> wide;
    wide.reserve(appearance.size() + 1);
    for (std::string::const_iterator it = appearance.begin(); it != appearance.end(); ++it) {
        wide.push_back(static_cast<unsigned char>(*it));
    }
    wide.push_back(0);
    return FPDFAnnot_SetAP(annot, FPDF_ANNOT_APPEARANCEMODE_NORMAL, wide.data());
}

static bool hasAppNoteAppearance(FPDF_ANNOTATION annot) {
    return !getAnnotWideString(annot, "MJColor").empty();
}

static bool readFloatRect(JNIEnv* env, jfloatArray values, FS_RECTF* rect) {
    if (values == NULL || env->GetArrayLength(values) < 4) {
        return false;
    }
    jfloat raw[4];
    env->GetFloatArrayRegion(values, 0, 4, raw);
    if (env->ExceptionCheck()) {
        return false;
    }
    rect->left = fmin(raw[0], raw[2]);
    rect->right = fmax(raw[0], raw[2]);
    rect->top = fmax(raw[1], raw[3]);
    rect->bottom = fmin(raw[1], raw[3]);
    return rect->right > rect->left && rect->top > rect->bottom;
}

JNI_FUNC(jobjectArray, PdfiumCore, nativeGetPageNotes)(JNI_ARGS,
    jlong pagePtr
) {
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    jclass noteClass = env->FindClass("com/shockwave/pdfium/PdfDocument$PageNote");
    if (noteClass == NULL) {
        return NULL;
    }
    if (page == NULL) {
        return env->NewObjectArray(0, noteClass, NULL);
    }
    jclass rectClass = env->FindClass("android/graphics/RectF");
    if (rectClass == NULL) {
        env->DeleteLocalRef(noteClass);
        return NULL;
    }
    jmethodID rectConstructor = env->GetMethodID(rectClass, "<init>", "(FFFF)V");
    jmethodID noteConstructor = env->GetMethodID(noteClass, "<init>",
            "(IILjava/lang/String;Landroid/graphics/RectF;ILjava/lang/String;Ljava/lang/String;Ljava/lang/String;Z)V");
    if (rectConstructor == NULL || noteConstructor == NULL) {
        env->DeleteLocalRef(rectClass);
        env->DeleteLocalRef(noteClass);
        return NULL;
    }

    std::vector<jobject> notes;
    int annotCount = FPDFPage_GetAnnotCount(page);
    for (int i = 0; i < annotCount; i++) {
        FPDF_ANNOTATION annot = FPDFPage_GetAnnot(page, i);
        if (annot == NULL) {
            continue;
        }
        if (!isListedNoteAnnotation(annot)) {
            FPDFPage_CloseAnnot(annot);
            continue;
        }
        FS_RECTF rect;
        if (!FPDFAnnot_GetRect(annot, &rect)) {
            FPDFPage_CloseAnnot(annot);
            continue;
        }
        FS_RECTF bounds = normalizedRect(rect);
        jobject rectObject = env->NewObject(rectClass, rectConstructor,
                static_cast<jfloat>(bounds.left),
                static_cast<jfloat>(bounds.top),
                static_cast<jfloat>(bounds.right),
                static_cast<jfloat>(bounds.bottom));
        if (rectObject == NULL) {
            FPDFPage_CloseAnnot(annot);
            continue;
        }
        unsigned int red = 255;
        unsigned int green = 235;
        unsigned int blue = 59;
        getNoteAnnotationColor(annot, &red, &green, &blue);
        int color = 0xFF000000 | ((red & 0xFF) << 16) | ((green & 0xFF) << 8) | (blue & 0xFF);
        std::vector<FPDF_WCHAR> date = getAnnotWideString(annot, "M");
        if (date.empty()) {
            date = getAnnotWideString(annot, "CreationDate");
        }
        jstring groupString = wideToJString(env, getAnnotWideString(annot, "MJGroup"));
        jstring contentsString = wideToJString(env, getAnnotWideString(annot, "Contents"));
        jstring authorString = wideToJString(env, getAnnotWideString(annot, "T"));
        jstring dateString = wideToJString(env, date);
        jobject noteObject = env->NewObject(noteClass, noteConstructor,
                static_cast<jint>(i), static_cast<jint>(FPDFAnnot_GetSubtype(annot)), groupString, rectObject,
                static_cast<jint>(color), contentsString, authorString, dateString,
                static_cast<jboolean>(hasAppNoteAppearance(annot)));
        if (noteObject != NULL) {
            notes.push_back(env->NewGlobalRef(noteObject));
            env->DeleteLocalRef(noteObject);
        }
        if (groupString != NULL) {
            env->DeleteLocalRef(groupString);
        }
        if (contentsString != NULL) {
            env->DeleteLocalRef(contentsString);
        }
        if (authorString != NULL) {
            env->DeleteLocalRef(authorString);
        }
        if (dateString != NULL) {
            env->DeleteLocalRef(dateString);
        }
        env->DeleteLocalRef(rectObject);
        FPDFPage_CloseAnnot(annot);
    }

    jobjectArray result = env->NewObjectArray(notes.size(), noteClass, NULL);
    for (jsize i = 0; i < static_cast<jsize>(notes.size()); i++) {
        env->SetObjectArrayElement(result, i, notes[i]);
        env->DeleteGlobalRef(notes[i]);
    }
    env->DeleteLocalRef(rectClass);
    env->DeleteLocalRef(noteClass);
    return result;
}

JNI_FUNC(jboolean, PdfiumCore, nativeCreateNoteAnnotation)(JNI_ARGS,
    jlong pagePtr,
    jfloatArray rectValues,
    jint red,
    jint green,
    jint blue,
    jstring contents,
    jstring groupKey,
    jstring creationDate
) {
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    FS_RECTF rect;
    if (page == NULL || !readFloatRect(env, rectValues, &rect)) {
        return false;
    }
    if (!FPDFAnnot_IsSupportedSubtype(FPDF_ANNOT_TEXT)) {
        return false;
    }
    std::string groupName = jstringToUtf8(env, groupKey);
    if (groupName.empty()) {
        groupName = makeAnnotName();
    }
    FPDF_ANNOTATION annot = FPDFPage_CreateAnnot(page, FPDF_ANNOT_TEXT);
    if (annot == NULL) {
        return false;
    }
    std::string name = makeAnnotName();
    std::string colorValue = colorToHex(red, green, blue);
    bool success = FPDFAnnot_SetRect(annot, &rect)
            && FPDFAnnot_SetColor(annot, FPDFANNOT_COLORTYPE_Color, red, green, blue, 255)
            && FPDFAnnot_SetFlags(annot, FPDF_ANNOT_FLAG_PRINT)
            && setAnnotWideString(env, annot, "Contents", contents)
            && setAnnotAsciiString(annot, "NM", name.c_str())
            && setAnnotAsciiString(annot, "MJGroup", groupName.c_str())
            && setAnnotAsciiString(annot, "MJColor", colorValue.c_str())
            && setAnnotWideString(env, annot, "CreationDate", creationDate)
            && setAnnotWideString(env, annot, "M", creationDate)
            && setNoteAppearance(annot, red, green, blue);
    int annotIndex = FPDFPage_GetAnnotIndex(page, annot);
    FPDFPage_CloseAnnot(annot);
    if (!success && annotIndex >= 0) {
        FPDFPage_RemoveAnnot(page, annotIndex);
    }
    return success;
}

JNI_FUNC(jboolean, PdfiumCore, nativeSetNoteAnnotationRect)(JNI_ARGS,
    jlong pagePtr,
    jint annotIndex,
    jstring groupKey,
    jfloatArray rectValues
) {
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    FS_RECTF rect;
    if (page == NULL || !readFloatRect(env, rectValues, &rect)) {
        return false;
    }
    int index = findNoteAnnotIndex(page, annotIndex, jstringToWide(env, groupKey));
    if (index < 0) {
        return false;
    }
    FPDF_ANNOTATION annot = FPDFPage_GetAnnot(page, index);
    if (annot == NULL) {
        return false;
    }
    bool success = FPDFAnnot_SetRect(annot, &rect);
    if (success && hasAppNoteAppearance(annot)) {
        unsigned int red = 255;
        unsigned int green = 235;
        unsigned int blue = 59;
        getAnnotStoredColor(annot, &red, &green, &blue);
        success = setNoteAppearance(annot, red, green, blue);
    }
    FPDFPage_CloseAnnot(annot);
    return success;
}

JNI_FUNC(jboolean, PdfiumCore, nativeSetNoteAnnotationHidden)(JNI_ARGS,
    jlong pagePtr,
    jint annotIndex,
    jstring groupKey,
    jboolean hidden
) {
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    if (page == NULL) {
        return false;
    }
    int index = findNoteAnnotIndex(page, annotIndex, jstringToWide(env, groupKey));
    if (index < 0) {
        return false;
    }
    FPDF_ANNOTATION annot = FPDFPage_GetAnnot(page, index);
    if (annot == NULL) {
        return false;
    }
    int flags = FPDFAnnot_GetFlags(annot);
    int updated = hidden ? (flags | FPDF_ANNOT_FLAG_HIDDEN) : (flags & ~FPDF_ANNOT_FLAG_HIDDEN);
    bool success = updated == flags || FPDFAnnot_SetFlags(annot, updated);
    FPDFPage_CloseAnnot(annot);
    return success;
}

JNI_FUNC(jboolean, PdfiumCore, nativeSetNoteAnnotationColor)(JNI_ARGS,
    jlong pagePtr,
    jint annotIndex,
    jstring groupKey,
    jint red,
    jint green,
    jint blue
) {
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    if (page == NULL) {
        return false;
    }
    int index = findNoteAnnotIndex(page, annotIndex, jstringToWide(env, groupKey));
    if (index < 0) {
        return false;
    }
    FPDF_ANNOTATION annot = FPDFPage_GetAnnot(page, index);
    if (annot == NULL) {
        return false;
    }
    std::string colorValue = colorToHex(red, green, blue);
    FPDFAnnot_SetAP(annot, FPDF_ANNOT_APPEARANCEMODE_NORMAL, NULL);
    bool success = FPDFAnnot_SetColor(annot, FPDFANNOT_COLORTYPE_Color, red, green, blue, 255)
            && setAnnotAsciiString(annot, "MJColor", colorValue.c_str())
            && setNoteAppearance(annot, red, green, blue);
    FPDFPage_CloseAnnot(annot);
    return success;
}

JNI_FUNC(jboolean, PdfiumCore, nativeSetNoteAnnotationText)(JNI_ARGS,
    jlong pagePtr,
    jint annotIndex,
    jstring groupKey,
    jstring text,
    jstring modifiedDate
) {
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    if (page == NULL) {
        return false;
    }
    int index = findNoteAnnotIndex(page, annotIndex, jstringToWide(env, groupKey));
    if (index < 0) {
        return false;
    }
    FPDF_ANNOTATION annot = FPDFPage_GetAnnot(page, index);
    if (annot == NULL) {
        return false;
    }
    bool success = setAnnotWideString(env, annot, "Contents", text)
            && setAnnotWideString(env, annot, "M", modifiedDate);
    FPDFPage_CloseAnnot(annot);
    return success;
}

JNI_FUNC(jboolean, PdfiumCore, nativeRemoveNoteAnnotation)(JNI_ARGS,
    jlong pagePtr,
    jint annotIndex,
    jstring groupKey
) {
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    if (page == NULL) {
        return false;
    }
    int index = findNoteAnnotIndex(page, annotIndex, jstringToWide(env, groupKey));
    if (index < 0) {
        return false;
    }
    FPDF_ANNOTATION annot = FPDFPage_GetAnnot(page, index);
    if (annot == NULL) {
        return false;
    }
    int popupIndex = linkedPopupIndex(page, annot);
    FPDFPage_CloseAnnot(annot);
    bool success = true;
    if (popupIndex > index && !FPDFPage_RemoveAnnot(page, popupIndex)) {
        success = false;
    }
    if (!FPDFPage_RemoveAnnot(page, index)) {
        success = false;
    }
    if (popupIndex >= 0 && popupIndex < index && !FPDFPage_RemoveAnnot(page, popupIndex)) {
        success = false;
    }
    return success;
}

}//extern C
