typedef char *jstring;
typedef void *jclass;
typedef const struct JNINative *JNIEnv;
struct JNINative { const char *(*GetStringUTFChars)(void *, jstring, void *); void (*ReleaseStringUTFChars)(void *, jstring, void *); };
#define JNICALL
#define JNIEXPORT
