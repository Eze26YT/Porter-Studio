#include <jni.h>
#include <stdio.h>
#include <string.h>
#include <sys/utsname.h>
#include <errno.h>
#include <sys/ptrace.h>
#include <sys/wait.h>
#include <unistd.h>
#include <signal.h>
#include <fcntl.h>

JNIEXPORT jstring JNICALL
Java_com_ezequiel_porterstudio_NativeRuntimeProbeActivity_nativeProbe(
        JNIEnv *env, jobject thiz) {
    (void) thiz;

    struct utsname info;
    char output[512];

    if (uname(&info) != 0) {
        snprintf(output, sizeof(output),
                 "PORTER_NATIVE_PROBE_ERROR\nuname failed: %s", strerror(errno));
        return (*env)->NewStringUTF(env, output);
    }

    snprintf(output, sizeof(output),
             "PORTER_NATIVE_PROBE_OK\n"
             "system=%s\n"
             "release=%s\n"
             "machine=%s\n"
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
                 "PORTER_PTRACE_UNAVAILABLE\nfork failed: %s", strerror(errno));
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
                 "PORTER_PTRACE_BLOCKED\nPTRACE_ATTACH failed: %s (errno=%d)",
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
                 "PORTER_PTRACE_INCONCLUSIVE\nwaitpid/status failed: %s",
                 saved ? strerror(saved) : "el proceso no quedó detenido");
        return (*env)->NewStringUTF(env, output);
    }

    if (ptrace(PTRACE_DETACH, child, NULL, NULL) != 0) {
        int saved = errno;
        kill(child, SIGKILL);
        while (waitpid(child, &status, 0) < 0 && errno == EINTR) {}
        snprintf(output, sizeof(output),
                 "PORTER_PTRACE_INCONCLUSIVE\nPTRACE_DETACH failed: %s",
                 strerror(saved));
        return (*env)->NewStringUTF(env, output);
    }

    kill(child, SIGKILL);
    while (waitpid(child, &status, 0) < 0 && errno == EINTR) {}

    snprintf(output, sizeof(output),
             "PORTER_PTRACE_OK\nPTRACE_ATTACH y PTRACE_DETACH funcionaron sobre un proceso hijo.");
    return (*env)->NewStringUTF(env, output);
}


/* Test fork + exec of a harmless Android system command. */
extern char **environ;

JNIEXPORT jstring JNICALL
Java_com_ezequiel_porterstudio_NativeRuntimeProbeActivity_nativeProbeExec(
        JNIEnv *env, jobject thiz) {
    (void) thiz;
    char output[512];
    int error_pipe[2];
    int status = 0;
    int exec_error = 0;

    if (pipe(error_pipe) != 0) {
        snprintf(output, sizeof(output), "PORTER_EXEC_INCONCLUSIVE\npipe failed: %s", strerror(errno));
        return (*env)->NewStringUTF(env, output);
    }
    if (fcntl(error_pipe[1], F_SETFD, FD_CLOEXEC) == -1) {
        int saved = errno;
        close(error_pipe[0]); close(error_pipe[1]);
        snprintf(output, sizeof(output), "PORTER_EXEC_INCONCLUSIVE\nfcntl failed: %s", strerror(saved));
        return (*env)->NewStringUTF(env, output);
    }

    pid_t child = fork();
    if (child < 0) {
        int saved = errno;
        close(error_pipe[0]); close(error_pipe[1]);
        snprintf(output, sizeof(output), "PORTER_EXEC_UNAVAILABLE\nfork failed: %s", strerror(saved));
        return (*env)->NewStringUTF(env, output);
    }
    if (child == 0) {
        close(error_pipe[0]);
        char *const argv[] = { (char *) "toybox", (char *) "true", NULL };
        execve("/system/bin/toybox", argv, environ);
        int saved = errno;
        (void) write(error_pipe[1], &saved, sizeof(saved));
        _exit(127);
    }

    close(error_pipe[1]);
    ssize_t bytes_read;
    do { bytes_read = read(error_pipe[0], &exec_error, sizeof(exec_error)); }
    while (bytes_read < 0 && errno == EINTR);
    close(error_pipe[0]);

    pid_t waited;
    do { waited = waitpid(child, &status, 0); }
    while (waited < 0 && errno == EINTR);

    if (bytes_read < 0 || waited != child) {
        int saved = errno;
        if (waited != child) {
            kill(child, SIGKILL);
            while (waitpid(child, &status, 0) < 0 && errno == EINTR) {}
        }
        snprintf(output, sizeof(output),
                 "PORTER_EXEC_INCONCLUSIVE\nprocess result could not be collected: %s",
                 strerror(saved));
    } else if (bytes_read > 0) {
        snprintf(output, sizeof(output),
                 "PORTER_EXEC_BLOCKED\nexecve(/system/bin/toybox) failed: %s (errno=%d)",
                 strerror(exec_error), exec_error);
    } else if (WIFEXITED(status) && WEXITSTATUS(status) == 0) {
        snprintf(output, sizeof(output),
                 "PORTER_EXEC_OK\ncommand=/system/bin/toybox true\nexit_code=0");
    } else if (WIFEXITED(status)) {
        snprintf(output, sizeof(output), "PORTER_EXEC_FAILED\ncommand exited with code %d", WEXITSTATUS(status));
    } else if (WIFSIGNALED(status)) {
        snprintf(output, sizeof(output), "PORTER_EXEC_FAILED\ncommand terminated by signal %d", WTERMSIG(status));
    } else {
        snprintf(output, sizeof(output), "PORTER_EXEC_INCONCLUSIVE\nunknown child process status");
    }
    return (*env)->NewStringUTF(env, output);
}
