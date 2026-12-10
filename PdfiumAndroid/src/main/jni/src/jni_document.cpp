#include "jni_shared.hpp"

struct FdFileWrite {
    FPDF_FILEWRITE fileWrite;
    int fd;
};

static int writeBlockToFd(FPDF_FILEWRITE* fileWrite, const void* data, unsigned long size) {
    FdFileWrite* fdFileWrite = reinterpret_cast<FdFileWrite*>(fileWrite);
    const char* buffer = static_cast<const char*>(data);
    unsigned long remaining = size;
    while (remaining > 0) {
        ssize_t written = write(fdFileWrite->fd, buffer, remaining);
        if (written < 0) {
            if (errno == EINTR) {
                continue;
            }
            LOGE("Failed to write PDF save block. Error:%d", errno);
            return 0;
        }
        if (written == 0) {
            return 0;
        }
        buffer += written;
        remaining -= written;
    }
    return 1;
}

inline long getFileSize(int fd){
    struct stat file_state;

    if(fstat(fd, &file_state) >= 0){
        return (long)(file_state.st_size);
    }else{
        LOGE("Error getting file size");
        return 0;
    }
}

static char* getErrorDescription(const long error) {
    char* description = NULL;
    switch(error) {
        case FPDF_ERR_SUCCESS:
            asprintf(&description, "No error.");
            break;
        case FPDF_ERR_FILE:
            asprintf(&description, "File not found or could not be opened.");
            break;
        case FPDF_ERR_FORMAT:
            asprintf(&description, "File not in PDF format or corrupted.");
            break;
        case FPDF_ERR_PASSWORD:
            asprintf(&description, "Incorrect password.");
            break;
        case FPDF_ERR_SECURITY:
            asprintf(&description, "Unsupported security scheme.");
            break;
        case FPDF_ERR_PAGE:
            asprintf(&description, "Page not found or content error.");
            break;
        default:
            asprintf(&description, "Unknown error.");
    }

    return description;
}

extern "C" { //For JNI support

static int getBlock(void* param, unsigned long position, unsigned char* outBuffer,
        unsigned long size) {
    const int fd = reinterpret_cast<intptr_t>(param);
    unsigned long totalRead = 0;
    while (totalRead < size) {
        const ssize_t readCount = pread(fd, outBuffer + totalRead, size - totalRead,
                                        position + totalRead);
        if (readCount < 0) {
            if (errno == EINTR) {
                continue;
            }
            LOGE("Cannot read from file descriptor. Error:%d", errno);
            return 0;
        }
        if (readCount == 0) {
            LOGE("Short read: wanted %lu bytes at %lu, got %lu", size, position, totalRead);
            return 0;
        }
        totalRead += (unsigned long) readCount;
    }
    return 1;
}

JNI_FUNC(jlong, PdfiumCore, nativeOpenDocument)(JNI_ARGS, jint fd, jstring password){

    size_t fileLength = (size_t)getFileSize(fd);
    if(fileLength <= 0) {
        jniThrowException(env, "java/io/IOException",
                                    "File is empty");
        return -1;
    }

    DocumentFile *docFile = new DocumentFile();

    FPDF_FILEACCESS loader;
    loader.m_FileLen = fileLength;
    loader.m_Param = reinterpret_cast<void*>(intptr_t(fd));
    loader.m_GetBlock = &getBlock;

    const char *cpassword = NULL;
    if (password != NULL) {
        cpassword = env->GetStringUTFChars(password, NULL);
    }

    FPDF_DOCUMENT document = FPDF_LoadCustomDocument(&loader, cpassword);

    if(cpassword != NULL) {
        env->ReleaseStringUTFChars(password, cpassword);
    }

    if (!document) {
        delete docFile;

        const long errorNum = FPDF_GetLastError();
        if (errorNum == FPDF_ERR_PASSWORD) {
            jniThrowException(env, "com/shockwave/pdfium/PdfPasswordException",
                                    "Password required or incorrect password.");
        }
        else {
            char* error = getErrorDescription(errorNum);
            jniThrowExceptionFmt(env, "java/io/IOException",
                                    "cannot create document: %s", error);

            free(error);
        }

        return -1;
    }

    docFile->pdfDocument = document;

    return reinterpret_cast<jlong>(docFile);
}

JNI_FUNC(jlong, PdfiumCore, nativeOpenMemDocument)(JNI_ARGS, jbyteArray data, jstring password) {
    DocumentFile *docFile = new DocumentFile();

    const char *cpassword = NULL;
    if(password != NULL) {
        cpassword = env->GetStringUTFChars(password, NULL);
    }

    jbyte *cData = env->GetByteArrayElements(data, NULL);
    int size = (int) env->GetArrayLength(data);
    jbyte *cDataCopy = new jbyte[size];
    memcpy(cDataCopy, cData, size);
    FPDF_DOCUMENT document = FPDF_LoadMemDocument( reinterpret_cast<const void*>(cDataCopy),
                                                          size, cpassword);
    env->ReleaseByteArrayElements(data, cData, JNI_ABORT);

    if(cpassword != NULL) {
        env->ReleaseStringUTFChars(password, cpassword);
    }

    if (!document) {
        delete[] cDataCopy;
        delete docFile;

        const long errorNum = FPDF_GetLastError();
        if(errorNum == FPDF_ERR_PASSWORD) {
            jniThrowException(env, "com/shockwave/pdfium/PdfPasswordException",
                                    "Password required or incorrect password.");
        } else {
            char* error = getErrorDescription(errorNum);
            jniThrowExceptionFmt(env, "java/io/IOException",
                                    "cannot create document: %s", error);

            free(error);
        }

        return -1;
    }

    docFile->pdfDocument = document;
    docFile->memBuffer = cDataCopy;

    return reinterpret_cast<jlong>(docFile);
}

JNI_FUNC(jint, PdfiumCore, nativeGetPageCount)(JNI_ARGS, jlong documentPtr){
    DocumentFile *doc = reinterpret_cast<DocumentFile*>(documentPtr);
    return (jint)FPDF_GetPageCount(doc->pdfDocument);
}

JNI_FUNC(void, PdfiumCore, nativeCloseDocument)(JNI_ARGS, jlong documentPtr){
    DocumentFile *doc = reinterpret_cast<DocumentFile*>(documentPtr);
    delete doc;
}

static jboolean saveDocumentToFd(DocumentFile *doc, jint fd, int flags){
    if (doc == NULL || doc->pdfDocument == NULL || fd < 0) {
        return false;
    }

    std::vector<FPDF_PAGE> unhiddenPages;
    for (std::set<FPDF_PAGE>::const_iterator it = doc->pagesWithAppHighlights.begin();
         it != doc->pagesWithAppHighlights.end(); ++it) {
        if (*it == NULL) {
            continue;
        }
        setAppHighlightsHidden(*it, false);
        unhiddenPages.push_back(*it);
    }

    FdFileWrite writer;
    writer.fileWrite.version = 1;
    writer.fileWrite.WriteBlock = &writeBlockToFd;
    writer.fd = fd;
    jboolean saved = FPDF_SaveAsCopy(doc->pdfDocument, &writer.fileWrite, flags);

    for (std::vector<FPDF_PAGE>::const_iterator it = unhiddenPages.begin();
         it != unhiddenPages.end(); ++it) {
        setAppHighlightsHidden(*it, true);
    }

    return saved;
}

JNI_FUNC(jboolean, PdfiumCore, nativeSaveAsCopyWithFlags)(JNI_ARGS, jlong documentPtr, jint fd, jint flags){
    return saveDocumentToFd(reinterpret_cast<DocumentFile*>(documentPtr), fd, (int)flags);
}

}//extern C
