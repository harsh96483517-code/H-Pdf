#include "jni_shared.hpp"

#include <utils/Mutex.h>
using namespace android;

static Mutex sLibraryLock;

static int sLibraryReferenceCount = 0;

bool setAnnotWideString(JNIEnv* env, FPDF_ANNOTATION annot, const char* key, jstring value) {
    if (value == NULL) {
        return true;
    }
    const jchar* chars = env->GetStringChars(value, NULL);
    if (chars == NULL) {
        return false;
    }
    jsize length = env->GetStringLength(value);
    std::vector<FPDF_WCHAR> wide(length + 1);
    for (jsize i = 0; i < length; i++) {
        wide[i] = static_cast<FPDF_WCHAR>(chars[i]);
    }
    wide[length] = 0;
    FPDF_BOOL result = FPDFAnnot_SetStringValue(annot, key, wide.data());
    env->ReleaseStringChars(value, chars);
    return result;
}

bool setAnnotAsciiString(FPDF_ANNOTATION annot, const char* key, const char* value) {
    std::vector<FPDF_WCHAR> wide;
    while (*value != '\0') {
        wide.push_back(static_cast<unsigned char>(*value));
        value++;
    }
    wide.push_back(0);
    return FPDFAnnot_SetStringValue(annot, key, wide.data());
}

std::string colorToHex(unsigned int red, unsigned int green, unsigned int blue) {
    char buffer[7];
    snprintf(buffer, sizeof(buffer), "%02X%02X%02X", red & 0xFF, green & 0xFF, blue & 0xFF);
    return std::string(buffer);
}

static bool hexDigitValue(FPDF_WCHAR digit, unsigned int* value) {
    if (digit >= '0' && digit <= '9') {
        *value = digit - '0';
        return true;
    }
    if (digit >= 'A' && digit <= 'F') {
        *value = digit - 'A' + 10;
        return true;
    }
    if (digit >= 'a' && digit <= 'f') {
        *value = digit - 'a' + 10;
        return true;
    }
    return false;
}

static bool parseHexColor(const std::vector<FPDF_WCHAR>& value,
                          unsigned int* red,
                          unsigned int* green,
                          unsigned int* blue) {
    if (value.size() != 6) {
        return false;
    }

    unsigned int components[3];
    for (int i = 0; i < 3; i++) {
        unsigned int high;
        unsigned int low;
        if (!hexDigitValue(value[i * 2], &high) || !hexDigitValue(value[i * 2 + 1], &low)) {
            return false;
        }
        components[i] = (high << 4) | low;
    }
    *red = components[0];
    *green = components[1];
    *blue = components[2];
    return true;
}

bool getAnnotStoredColor(FPDF_ANNOTATION annot,
                         unsigned int* red,
                         unsigned int* green,
                         unsigned int* blue) {
    return parseHexColor(getAnnotWideString(annot, "MJColor"), red, green, blue);
}

std::string makeAnnotName() {
    static unsigned long counter = 0;
    struct timespec time;
    clock_gettime(CLOCK_REALTIME, &time);
    char buffer[96];
    snprintf(buffer, sizeof(buffer), "MJPDF-%lld-%lld-%lu",
             static_cast<long long>(time.tv_sec),
             static_cast<long long>(time.tv_nsec),
             ++counter);
    return std::string(buffer);
}

std::vector<FPDF_WCHAR> jstringToWide(JNIEnv* env, jstring value) {
    std::vector<FPDF_WCHAR> wide;
    if (value == NULL) {
        return wide;
    }
    const jchar* chars = env->GetStringChars(value, NULL);
    if (chars == NULL) {
        return wide;
    }
    jsize length = env->GetStringLength(value);
    wide.reserve(length);
    for (jsize i = 0; i < length; i++) {
        wide.push_back(static_cast<FPDF_WCHAR>(chars[i]));
    }
    env->ReleaseStringChars(value, chars);
    return wide;
}

double monotonicMillis() {
    struct timespec now;
    clock_gettime(CLOCK_MONOTONIC, &now);
    return now.tv_sec * 1000.0 + now.tv_nsec / 1000000.0;
}

std::string jstringToUtf8(JNIEnv* env, jstring value) {
    if (value == NULL) {
        return std::string();
    }
    const char* chars = env->GetStringUTFChars(value, NULL);
    if (chars == NULL) {
        return std::string();
    }
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}

std::vector<FPDF_WCHAR> getAnnotWideString(FPDF_ANNOTATION annot, const char* key) {
    std::vector<FPDF_WCHAR> empty;
    unsigned long bytes = FPDFAnnot_GetStringValue(annot, key, NULL, 0);
    if (bytes <= sizeof(FPDF_WCHAR)) {
        return empty;
    }

    unsigned long bufferBytes = bytes + sizeof(FPDF_WCHAR);
    std::vector<FPDF_WCHAR> value(bufferBytes / sizeof(FPDF_WCHAR));
    unsigned long copied = FPDFAnnot_GetStringValue(annot, key, value.data(), bufferBytes);
    if (copied == 0 || copied > bufferBytes) {
        return empty;
    }
    value.resize(copied / sizeof(FPDF_WCHAR));
    if (!value.empty() && value.back() == 0) {
        value.pop_back();
    }
    return value;
}

static bool wideEqualsAscii(const std::vector<FPDF_WCHAR>& wide, const char* ascii) {
    size_t length = strlen(ascii);
    if (wide.size() != length) {
        return false;
    }
    for (size_t i = 0; i < length; i++) {
        if (wide[i] != static_cast<unsigned char>(ascii[i])) {
            return false;
        }
    }
    return true;
}

bool wideEquals(const std::vector<FPDF_WCHAR>& left, const std::vector<FPDF_WCHAR>& right) {
    if (left.size() != right.size()) {
        return false;
    }
    for (size_t i = 0; i < left.size(); i++) {
        if (left[i] != right[i]) {
            return false;
        }
    }
    return true;
}

jstring wideToJString(JNIEnv* env, const std::vector<FPDF_WCHAR>& wide) {
    if (wide.empty()) {
        return env->NewStringUTF("");
    }
    std::vector<jchar> chars(wide.size());
    for (size_t i = 0; i < wide.size(); i++) {
        chars[i] = static_cast<jchar>(wide[i]);
    }
    return env->NewString(chars.data(), chars.size());
}

static bool isTextMarkSubtype(FPDF_ANNOTATION_SUBTYPE subtype) {
    return subtype == FPDF_ANNOT_HIGHLIGHT || subtype == FPDF_ANNOT_UNDERLINE;
}

bool isAppHighlightAnnotation(FPDF_ANNOTATION annot) {
    if (annot == NULL || !isTextMarkSubtype(FPDFAnnot_GetSubtype(annot))) {
        return false;
    }
    std::vector<FPDF_WCHAR> group = getAnnotWideString(annot, "MJGroup");
    if (!group.empty()) {
        return true;
    }
    return wideEqualsAscii(getAnnotWideString(annot, "T"), "MJ PDF");
}

bool isListedHighlightAnnotation(FPDF_ANNOTATION annot) {
    FPDF_ANNOTATION_SUBTYPE subtype = FPDFAnnot_GetSubtype(annot);
    return subtype == FPDF_ANNOT_HIGHLIGHT || (subtype == FPDF_ANNOT_UNDERLINE && isAppHighlightAnnotation(annot));
}

int linkedPopupIndex(FPDF_PAGE page, FPDF_ANNOTATION annot) {
    FPDF_ANNOTATION popup = FPDFAnnot_GetLinkedAnnot(annot, "Popup");
    if (popup == NULL) {
        return -1;
    }
    int index = FPDFAnnot_GetSubtype(popup) == FPDF_ANNOT_POPUP ? FPDFPage_GetAnnotIndex(page, popup) : -1;
    FPDFPage_CloseAnnot(popup);
    return index;
}

bool setAppHighlightsHidden(FPDF_PAGE page, bool hidden) {
    if (page == NULL) {
        return false;
    }
    bool matchedAny = false;
    int annotCount = FPDFPage_GetAnnotCount(page);
    for (int i = 0; i < annotCount; i++) {
        FPDF_ANNOTATION annot = FPDFPage_GetAnnot(page, i);
        if (annot == NULL) {
            continue;
        }
        if (isAppHighlightAnnotation(annot)) {
            matchedAny = true;
            int flags = FPDFAnnot_GetFlags(annot);
            int updated = hidden ? (flags | FPDF_ANNOT_FLAG_HIDDEN)
                                 : (flags & ~FPDF_ANNOT_FLAG_HIDDEN);
            if (updated != flags) {
                FPDFAnnot_SetFlags(annot, updated);
            }
        }
        FPDFPage_CloseAnnot(annot);
    }
    return matchedAny;
}

FS_RECTF normalizedRect(FS_RECTF rect) {
    FS_RECTF normalized;
    normalized.left = fmin(rect.left, rect.right);
    normalized.right = fmax(rect.left, rect.right);
    normalized.bottom = fmin(rect.bottom, rect.top);
    normalized.top = fmax(rect.bottom, rect.top);
    return normalized;
}

void initLibraryIfNeed(){
    Mutex::Autolock lock(sLibraryLock);
    if(sLibraryReferenceCount == 0){
        LOGD("Init FPDF library");
        FPDF_InitLibrary();
    }
    sLibraryReferenceCount++;
}

static void destroyLibraryIfNeed(){
    Mutex::Autolock lock(sLibraryLock);
    sLibraryReferenceCount--;
    if(sLibraryReferenceCount == 0){
        LOGD("Destroy FPDF library");
        FPDF_DestroyLibrary();
    }
}

DocumentFile::~DocumentFile(){
    if(formHandle != NULL){
        FPDFDOC_ExitFormFillEnvironment(formHandle);
    }
    if(pdfDocument != NULL){
        FPDF_CloseDocument(pdfDocument);
    }
    if(memBuffer != NULL){
        delete[] memBuffer;
    }

    destroyLibraryIfNeed();
}

FPDF_FORMHANDLE ensureFormHandle(DocumentFile *doc) {
    if (doc == NULL || doc->pdfDocument == NULL) {
        return NULL;
    }
    if (doc->formHandle == NULL) {
        memset(&doc->formFillInfo, 0, sizeof(doc->formFillInfo));
        doc->formFillInfo.version = 1;
        doc->formHandle = FPDFDOC_InitFormFillEnvironment(doc->pdfDocument, &doc->formFillInfo);
    }
    return doc->formHandle;
}

int jniThrowException(JNIEnv* env, const char* className, const char* message) {
    jclass exClass = env->FindClass(className);
    if (exClass == NULL) {
        LOGE("Unable to find exception class %s", className);
        return -1;
    }

    if(env->ThrowNew(exClass, message ) != JNI_OK) {
        LOGE("Failed throwing '%s' '%s'", className, message);
        return -1;
    }

    return 0;
}

int jniThrowExceptionFmt(JNIEnv* env, const char* className, const char* fmt, ...) {
    va_list args;
    va_start(args, fmt);
    char msgBuf[512];
    vsnprintf(msgBuf, sizeof(msgBuf), fmt, args);
    va_end(args);
    return jniThrowException(env, className, msgBuf);
}

jobject NewLong(JNIEnv* env, jlong value) {
    jclass cls = env->FindClass("java/lang/Long");
    if (cls == NULL) {
        return NULL;
    }
    jmethodID methodID = env->GetMethodID(cls, "<init>", "(J)V");
    if (methodID == NULL) {
        return NULL;
    }
    return env->NewObject(cls, methodID, value);
}

jobject NewInteger(JNIEnv* env, jint value) {
    jclass cls = env->FindClass("java/lang/Integer");
    if (cls == NULL) {
        return NULL;
    }
    jmethodID methodID = env->GetMethodID(cls, "<init>", "(I)V");
    if (methodID == NULL) {
        return NULL;
    }
    return env->NewObject(cls, methodID, value);
}
