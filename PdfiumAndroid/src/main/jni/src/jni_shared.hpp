#ifndef _JNI_SHARED_HPP_
#define _JNI_SHARED_HPP_

#include "util.hpp"

extern "C" {
    #include <unistd.h>
    #include <sys/mman.h>
    #include <sys/stat.h>
    #include <errno.h>
    #include <string.h>
    #include <stdio.h>
    #include <stdlib.h>
    #include <math.h>
    #include <time.h>
}

#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <android/bitmap.h>

#include <fpdfview.h>
#include <fpdf_doc.h>
#include <fpdf_text.h>
#include <fpdf_searchex.h>
#include <fpdf_annot.h>
#include <fpdf_formfill.h>
#include <fpdf_edit.h>
#include <fpdf_save.h>
#include <fpdf_progressive.h>
#include <fpdf_transformpage.h>
#include <string>

#include <algorithm>
#include <float.h>
#include <set>
#include <vector>

void initLibraryIfNeed();

class DocumentFile {
    public:
    FPDF_DOCUMENT pdfDocument = NULL;
    jbyte *memBuffer = NULL;
    std::set<FPDF_PAGE> pagesWithAppHighlights;
    FPDF_FORMFILLINFO formFillInfo;
    FPDF_FORMHANDLE formHandle = NULL;

    DocumentFile() { initLibraryIfNeed(); }
    ~DocumentFile();
};

FPDF_FORMHANDLE ensureFormHandle(DocumentFile *doc);

template <class string_type>
inline typename string_type::value_type* WriteInto(string_type* str, size_t length_with_null) {
  str->reserve(length_with_null);
  str->resize(length_with_null - 1);
  return &((*str)[0]);
}

int jniThrowException(JNIEnv* env, const char* className, const char* message);
int jniThrowExceptionFmt(JNIEnv* env, const char* className, const char* fmt, ...);
jobject NewLong(JNIEnv* env, jlong value);
jobject NewInteger(JNIEnv* env, jint value);

bool setAnnotWideString(JNIEnv* env, FPDF_ANNOTATION annot, const char* key, jstring value);
std::vector<FPDF_WCHAR> getAnnotWideString(FPDF_ANNOTATION annot, const char* key);
bool setAnnotAsciiString(FPDF_ANNOTATION annot, const char* key, const char* value);
std::string colorToHex(unsigned int red, unsigned int green, unsigned int blue);
bool getAnnotStoredColor(FPDF_ANNOTATION annot,
                         unsigned int* red,
                         unsigned int* green,
                         unsigned int* blue);
std::string makeAnnotName();
std::vector<FPDF_WCHAR> jstringToWide(JNIEnv* env, jstring value);
std::string jstringToUtf8(JNIEnv* env, jstring value);
double monotonicMillis();
bool wideEquals(const std::vector<FPDF_WCHAR>& left, const std::vector<FPDF_WCHAR>& right);
jstring wideToJString(JNIEnv* env, const std::vector<FPDF_WCHAR>& wide);
bool isAppHighlightAnnotation(FPDF_ANNOTATION annot);
bool isListedHighlightAnnotation(FPDF_ANNOTATION annot);
int linkedPopupIndex(FPDF_PAGE page, FPDF_ANNOTATION annot);
bool setAppHighlightsHidden(FPDF_PAGE page, bool hidden);
FS_RECTF normalizedRect(FS_RECTF rect);

#endif
