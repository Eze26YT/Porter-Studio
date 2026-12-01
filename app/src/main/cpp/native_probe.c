#include <jni.h>
#include <stdio.h>
#include <string.h>
#include <sys/utsname.h>
#include <errno.h>

JNIEXPORT jstring JNICALL
Java_com_ezequiel_porterstudio_NativeRuntimeProbeActivity_nativeProbe(
        JNIEnv *env, jobject thiz) {
    (void) thiz;

    struct utsname info;
    char output[512];

    if (uname(&info) != 0) {
        snprintf(output, sizeof(output),
                 "PORTER_NATIVE_PROBE_ERROR\\nuname failed: %s", strerror(errno));
        return (*env)->NewStringUTF(env, output);
    }

    snprintf(output, sizeof(output),
             "PORTER_NATIVE_PROBE_OK\\n"
             "system=%s\\n"
             "release=%s\\n"
             "machine=%s\\n"
             "execution=JNI shared library",
             info.sysname, info.release, info.machine);

    return (*env)->NewStringUTF(env, output);
}
