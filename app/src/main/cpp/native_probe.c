#include <jni.h>
#include <stdio.h>
#include <string.h>
#include <sys/utsname.h>
#include <errno.h>
#include <sys/ptrace.h>
#include <sys/wait.h>
#include <unistd.h>
#include <signal.h>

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

/*
 * Checks whether this app process can ptrace a child process it created.
 * This is a narrow prerequisite probe for evaluating PRoot; it does not
 * establish that PRoot or a complete Linux userspace will work on Android.
 */
JNIEXPORT jstring JNICALL
Java_com_ezequiel_porterstudio_NativeRuntimeProbeActivity_nativeProbePtrace(
        JNIEnv *env, jobject thiz) {
    (void) thiz;
    char output[512];
    int status = 0;

    pid_t child = fork();
    if (child < 0) {
        snprintf(output, sizeof(output),
                 "PORTER_PTRACE_UNAVAILABLE\\nfork failed: %s", strerror(errno));
        return (*env)->NewStringUTF(env, output);
    }

    if (child == 0) {
        for (;;) pause();
    }

    if (ptrace(PTRACE_ATTACH, child, NULL, NULL) != 0) {
        int saved = errno;
        kill(child, SIGKILL);
        while (waitpid(child, &status, 0) < 0 && errno == EINTR) {}
        snprintf(output, sizeof(output),
                 "PORTER_PTRACE_BLOCKED\\nPTRACE_ATTACH failed: %s (errno=%d)",
                 strerror(saved), saved);
        return (*env)->NewStringUTF(env, output);
    }

    pid_t waited;
    do {
        waited = waitpid(child, &status, 0);
    } while (waited < 0 && errno == EINTR);

    if (waited != child || !WIFSTOPPED(status)) {
        int saved = waited < 0 ? errno : 0;
        ptrace(PTRACE_DETACH, child, NULL, NULL);
        kill(child, SIGKILL);
        while (waitpid(child, &status, 0) < 0 && errno == EINTR) {}
        snprintf(output, sizeof(output),
                 "PORTER_PTRACE_INCONCLUSIVE\\nwaitpid/status failed: %s",
                 saved ? strerror(saved) : "el proceso no quedó detenido");
        return (*env)->NewStringUTF(env, output);
    }

    if (ptrace(PTRACE_DETACH, child, NULL, NULL) != 0) {
        int saved = errno;
        kill(child, SIGKILL);
        while (waitpid(child, &status, 0) < 0 && errno == EINTR) {}
        snprintf(output, sizeof(output),
                 "PORTER_PTRACE_INCONCLUSIVE\\nPTRACE_DETACH failed: %s",
                 strerror(saved));
        return (*env)->NewStringUTF(env, output);
    }

    kill(child, SIGKILL);
    while (waitpid(child, &status, 0) < 0 && errno == EINTR) {}

    snprintf(output, sizeof(output),
             "PORTER_PTRACE_OK\\nPTRACE_ATTACH y PTRACE_DETACH funcionaron sobre un proceso hijo.");
    return (*env)->NewStringUTF(env, output);
}
