#include "jni_shared.hpp"

extern "C" { //For JNI support

static jlong loadPageInternal(JNIEnv *env, DocumentFile *doc, int pageIndex){
    try {
        if (doc == NULL) throw "Get page document null";

        FPDF_DOCUMENT pdfDoc = doc->pdfDocument;
        if (pdfDoc != NULL) {
            FPDF_PAGE page = FPDF_LoadPage(pdfDoc, pageIndex);
            if (page == NULL) {
                throw "Loaded page is null";
            }
            if (setAppHighlightsHidden(page, true)) {
                doc->pagesWithAppHighlights.insert(page);
            }
            return reinterpret_cast<jlong>(page);
        }
        else {
            throw "Get page pdf document null";
        }
    }
    catch(const char *msg) {
        LOGE("%s", msg);
        jniThrowException(env, "java/lang/IllegalStateException", "cannot load page");
        return -1;
    }
}

static void closePageInternal(DocumentFile *doc, jlong pagePtr) {
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    if (doc != NULL && doc->pagesWithAppHighlights.erase(page) > 0) {
        setAppHighlightsHidden(page, false);
    }
    if (doc != NULL && doc->formHandle != NULL) {
        FORM_OnBeforeClosePage(page, doc->formHandle);
    }
    FPDF_ClosePage(page);
}

JNI_FUNC(jlong, PdfiumCore, nativeLoadPage)(JNI_ARGS, jlong docPtr, jint pageIndex){
    DocumentFile *doc = reinterpret_cast<DocumentFile*>(docPtr);
    return loadPageInternal(env, doc, (int)pageIndex);
}

JNI_FUNC(jlongArray, PdfiumCore, nativeLoadPages)(JNI_ARGS, jlong docPtr, jint fromIndex, jint toIndex){
    DocumentFile *doc = reinterpret_cast<DocumentFile*>(docPtr);

    if(toIndex < fromIndex) return NULL;
    std::vector<jlong> pages;
    pages.reserve((size_t)(toIndex - fromIndex + 1));

    for(int i = 0; i <= (toIndex - fromIndex); i++){
        jlong page = loadPageInternal(env, doc, (int)(i + fromIndex));
        if (page == -1 || env->ExceptionCheck()) {
            return NULL;
        }
        pages.push_back(page);
    }

    jlongArray javaPages = env -> NewLongArray( (jsize)pages.size() );
    if (javaPages == NULL) {
        return NULL;
    }
    env -> SetLongArrayRegion(javaPages, 0, (jsize)pages.size(), pages.data());

    return javaPages;
}

JNI_FUNC(void, PdfiumCore, nativeClosePage)(JNI_ARGS, jlong docPtr, jlong pagePtr) {
    DocumentFile *doc = reinterpret_cast<DocumentFile*>(docPtr);
    closePageInternal(doc, pagePtr);
}

JNI_FUNC(jint, PdfiumCore, nativeGetPageWidthPixel)(JNI_ARGS, jlong pagePtr, jint dpi) {
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    return (jint)(FPDF_GetPageWidth(page) * dpi / 72);
}
JNI_FUNC(jint, PdfiumCore, nativeGetPageHeightPixel)(JNI_ARGS, jlong pagePtr, jint dpi) {
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    return (jint)(FPDF_GetPageHeight(page) * dpi / 72);
}

JNI_FUNC(jint, PdfiumCore, nativeGetPageWidthPoint)(JNI_ARGS, jlong pagePtr){
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    return (jint)FPDF_GetPageWidth(page);
}
JNI_FUNC(jint, PdfiumCore, nativeGetPageHeightPoint)(JNI_ARGS, jlong pagePtr){
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    return (jint)FPDF_GetPageHeight(page);
}

JNI_FUNC(jobject, PdfiumCore, nativeGetPageSizeByIndex)(JNI_ARGS, jlong docPtr, jint pageIndex, jint dpi){
    DocumentFile *doc = reinterpret_cast<DocumentFile*>(docPtr);
    if(doc == NULL) {
        LOGE("Document is null");

        jniThrowException(env, "java/lang/IllegalStateException",
                               "Document is null");
        return NULL;
    }

    double width, height;
    int result = FPDF_GetPageSizeByIndex(doc->pdfDocument, pageIndex, &width, &height);
    //LOGD("width : %.2f", width);
    //LOGD("height: %.2f", height);

    if (result == 0) {
        width = 0;
        height = 0;
    }

    jint widthInt = (jint) (width * dpi / 72);
    jint heightInt = (jint) (height * dpi / 72);

    jclass clazz = env->FindClass("com/shockwave/pdfium/util/Size");
    jmethodID constructorID = env->GetMethodID(clazz, "<init>", "(II)V");
    return env->NewObject(clazz, constructorID, widthInt, heightInt);
}

JNI_FUNC(jobject, PdfiumCore, nativeGetPageSizePointByIndex)(JNI_ARGS, jlong docPtr, jint pageIndex){
    DocumentFile *doc = reinterpret_cast<DocumentFile*>(docPtr);
    if(doc == NULL) {
        LOGE("Document is null");

        jniThrowException(env, "java/lang/IllegalStateException",
                               "Document is null");
        return NULL;
    }

    double width, height;
    int result = FPDF_GetPageSizeByIndex(doc->pdfDocument, pageIndex, &width, &height);
    if (result == 0) {
        width = 0;
        height = 0;
    }

    jclass clazz = env->FindClass("com/shockwave/pdfium/util/SizeF");
    jmethodID constructorID = env->GetMethodID(clazz, "<init>", "(FF)V");
    return env->NewObject(clazz, constructorID, static_cast<jfloat>(width), static_cast<jfloat>(height));
}

JNI_FUNC(jfloatArray, PdfiumCore, nativeGetPageGeometry)(JNI_ARGS, jlong pagePtr){
    FPDF_PAGE page = reinterpret_cast<FPDF_PAGE>(pagePtr);
    if (page == NULL) {
        return NULL;
    }
    FS_RECTF box;
    if (!FPDF_GetPageBoundingBox(page, &box)) {
        return NULL;
    }
    jfloat values[5];
    values[0] = box.left;
    values[1] = box.bottom;
    values[2] = box.right;
    values[3] = box.top;
    values[4] = (jfloat) FPDFPage_GetRotation(page);
    jfloatArray result = env->NewFloatArray(5);
    if (result == NULL) {
        return NULL;
    }
    env->SetFloatArrayRegion(result, 0, 5, values);
    return result;
}

}//extern C
