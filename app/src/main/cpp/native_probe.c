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
#include <stdlib.h>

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


/* Attempts to execute a packaged NDK-built ELF copied into app-private filesDir. */
JNIEXPORT jstring JNICALL
Java_com_ezequiel_porterstudio_NativeRuntimeProbeActivity_nativeProbePrivateExec(
        JNIEnv *env, jobject thiz, jstring executable_path) {
    (void) thiz;
    char output[1536];
    char captured[768];
    size_t used = 0;
    int stdout_pipe[2];
    int error_pipe[2];
    int exec_error = 0;
    int status = 0;

    const char *path = (*env)->GetStringUTFChars(env, executable_path, NULL);
    if (path == NULL) {
        return (*env)->NewStringUTF(env, "PORTER_PRIVATE_EXEC_INCONCLUSIVE\nCould not read executable path.");
    }

    if (pipe(stdout_pipe) != 0) {
        int saved = errno;
        (*env)->ReleaseStringUTFChars(env, executable_path, path);
        snprintf(output, sizeof(output), "PORTER_PRIVATE_EXEC_INCONCLUSIVE\nstdout pipe failed: %s", strerror(saved));
        return (*env)->NewStringUTF(env, output);
    }
    if (pipe(error_pipe) != 0) {
        int saved = errno;
        close(stdout_pipe[0]); close(stdout_pipe[1]);
        (*env)->ReleaseStringUTFChars(env, executable_path, path);
        snprintf(output, sizeof(output), "PORTER_PRIVATE_EXEC_INCONCLUSIVE\nerror pipe failed: %s", strerror(saved));
        return (*env)->NewStringUTF(env, output);
    }
    if (fcntl(error_pipe[1], F_SETFD, FD_CLOEXEC) == -1) {
        int saved = errno;
        close(stdout_pipe[0]); close(stdout_pipe[1]);
        close(error_pipe[0]); close(error_pipe[1]);
        (*env)->ReleaseStringUTFChars(env, executable_path, path);
        snprintf(output, sizeof(output), "PORTER_PRIVATE_EXEC_INCONCLUSIVE\nfcntl failed: %s", strerror(saved));
        return (*env)->NewStringUTF(env, output);
    }

    pid_t child = fork();
    if (child < 0) {
        int saved = errno;
        close(stdout_pipe[0]); close(stdout_pipe[1]);
        close(error_pipe[0]); close(error_pipe[1]);
        (*env)->ReleaseStringUTFChars(env, executable_path, path);
        snprintf(output, sizeof(output), "PORTER_PRIVATE_EXEC_UNAVAILABLE\nfork failed: %s", strerror(saved));
        return (*env)->NewStringUTF(env, output);
    }
    if (child == 0) {
        close(stdout_pipe[0]);
        close(error_pipe[0]);
        if (dup2(stdout_pipe[1], STDOUT_FILENO) < 0 ||
            dup2(stdout_pipe[1], STDERR_FILENO) < 0) {
            int saved = errno;
            (void) write(error_pipe[1], &saved, sizeof(saved));
            _exit(126);
        }
        close(stdout_pipe[1]);
        char *const argv[] = { (char *) "porter_exec_probe", NULL };
        char *const child_env[] = { (char *) "PATH=/system/bin", NULL };
        execve(path, argv, child_env);
        int saved = errno;
        (void) write(error_pipe[1], &saved, sizeof(saved));
        _exit(127);
    }

    close(stdout_pipe[1]);
    close(error_pipe[1]);
    ssize_t count;
    while ((count = read(stdout_pipe[0], captured + used, sizeof(captured) - used - 1)) > 0) {
        used += (size_t) count;
        if (used >= sizeof(captured) - 1) break;
    }
    if (count < 0 && errno != EINTR) {
        /* Preserve collected output; wait status below remains authoritative. */
    }
    captured[used] = '\0';
    close(stdout_pipe[0]);

    ssize_t error_bytes;
    do { error_bytes = read(error_pipe[0], &exec_error, sizeof(exec_error)); }
    while (error_bytes < 0 && errno == EINTR);
    close(error_pipe[0]);

    pid_t waited;
    do { waited = waitpid(child, &status, 0); }
    while (waited < 0 && errno == EINTR);
    (*env)->ReleaseStringUTFChars(env, executable_path, path);

    if (waited != child || error_bytes < 0) {
        int saved = errno;
        snprintf(output, sizeof(output),
                 "PORTER_PRIVATE_EXEC_INCONCLUSIVE\nCould not collect process result: %s\n%s",
                 strerror(saved), captured);
    } else if (error_bytes > 0) {
        snprintf(output, sizeof(output),
                 "PORTER_PRIVATE_EXEC_BLOCKED\nexecve failed: %s (errno=%d)\n%s",
                 strerror(exec_error), exec_error, captured);
    } else if (WIFEXITED(status) && WEXITSTATUS(status) == 0) {
        snprintf(output, sizeof(output),
                 "PORTER_PRIVATE_EXEC_OK\nexit_code=0\n%s", captured);
    } else if (WIFEXITED(status)) {
        snprintf(output, sizeof(output),
                 "PORTER_PRIVATE_EXEC_FAILED\nexit_code=%d\n%s",
                 WEXITSTATUS(status), captured);
    } else if (WIFSIGNALED(status)) {
        snprintf(output, sizeof(output),
                 "PORTER_PRIVATE_EXEC_FAILED\nsignal=%d\n%s",
                 WTERMSIG(status), captured);
    } else {
        snprintf(output, sizeof(output), "PORTER_PRIVATE_EXEC_INCONCLUSIVE\nunknown child status\n%s", captured);
    }
    return (*env)->NewStringUTF(env, output);
}


/* Starts the Android/Bionic PRoot binary and asks it for its version. */
JNIEXPORT jstring JNICALL
Java_com_ezequiel_porterstudio_NativeRuntimeProbeActivity_nativeProbeProot(
        JNIEnv *env, jobject thiz, jstring executable_path, jstring loader_path) {
    (void) thiz;
    char output[1536];
    char captured[1024];
    size_t used = 0;
    int stdout_pipe[2];
    int error_pipe[2];
    int exec_error = 0;
    int status = 0;

    const char *executable = (*env)->GetStringUTFChars(env, executable_path, NULL);
    const char *loader = (*env)->GetStringUTFChars(env, loader_path, NULL);
    if (executable == NULL || loader == NULL) {
        if (executable != NULL) (*env)->ReleaseStringUTFChars(env, executable_path, executable);
        if (loader != NULL) (*env)->ReleaseStringUTFChars(env, loader_path, loader);
        return (*env)->NewStringUTF(env, "PORTER_PROOT_INCONCLUSIVE\nCould not read PRoot paths.");
    }

    size_t loader_env_size = strlen(loader) + sizeof("PROOT_LOADER=");
    char *loader_env = malloc(loader_env_size);
    if (loader_env == NULL) {
        (*env)->ReleaseStringUTFChars(env, executable_path, executable);
        (*env)->ReleaseStringUTFChars(env, loader_path, loader);
        return (*env)->NewStringUTF(env, "PORTER_PROOT_INCONCLUSIVE\nCould not allocate environment.");
    }
    snprintf(loader_env, loader_env_size, "PROOT_LOADER=%s", loader);

    if (pipe(stdout_pipe) != 0) {
        int saved = errno;
        free(loader_env);
        (*env)->ReleaseStringUTFChars(env, executable_path, executable);
        (*env)->ReleaseStringUTFChars(env, loader_path, loader);
        snprintf(output, sizeof(output), "PORTER_PROOT_INCONCLUSIVE\nstdout pipe failed: %s", strerror(saved));
        return (*env)->NewStringUTF(env, output);
    }
    if (pipe(error_pipe) != 0) {
        int saved = errno;
        close(stdout_pipe[0]); close(stdout_pipe[1]);
        free(loader_env);
        (*env)->ReleaseStringUTFChars(env, executable_path, executable);
        (*env)->ReleaseStringUTFChars(env, loader_path, loader);
        snprintf(output, sizeof(output), "PORTER_PROOT_INCONCLUSIVE\nerror pipe failed: %s", strerror(saved));
        return (*env)->NewStringUTF(env, output);
    }
    if (fcntl(error_pipe[1], F_SETFD, FD_CLOEXEC) == -1) {
        int saved = errno;
        close(stdout_pipe[0]); close(stdout_pipe[1]);
        close(error_pipe[0]); close(error_pipe[1]);
        free(loader_env);
        (*env)->ReleaseStringUTFChars(env, executable_path, executable);
        (*env)->ReleaseStringUTFChars(env, loader_path, loader);
        snprintf(output, sizeof(output), "PORTER_PROOT_INCONCLUSIVE\nfcntl failed: %s", strerror(saved));
        return (*env)->NewStringUTF(env, output);
    }

    pid_t child = fork();
    if (child < 0) {
        int saved = errno;
        close(stdout_pipe[0]); close(stdout_pipe[1]);
        close(error_pipe[0]); close(error_pipe[1]);
        free(loader_env);
        (*env)->ReleaseStringUTFChars(env, executable_path, executable);
        (*env)->ReleaseStringUTFChars(env, loader_path, loader);
        snprintf(output, sizeof(output), "PORTER_PROOT_UNAVAILABLE\nfork failed: %s", strerror(saved));
        return (*env)->NewStringUTF(env, output);
    }

    if (child == 0) {
        close(stdout_pipe[0]);
        close(error_pipe[0]);
        if (dup2(stdout_pipe[1], STDOUT_FILENO) < 0 ||
            dup2(stdout_pipe[1], STDERR_FILENO) < 0) {
            int saved = errno;
            (void) write(error_pipe[1], &saved, sizeof(saved));
            _exit(126);
        }
        close(stdout_pipe[1]);
        char *const argv[] = { (char *) "porter-proot", (char *) "--version", NULL };
        char *const child_env[] = { loader_env, (char *) "PATH=/system/bin", NULL };
        execve(executable, argv, child_env);
        int saved = errno;
        (void) write(error_pipe[1], &saved, sizeof(saved));
        _exit(127);
    }

    close(stdout_pipe[1]);
    close(error_pipe[1]);
    ssize_t count;
    while ((count = read(stdout_pipe[0], captured + used, sizeof(captured) - used - 1)) > 0) {
        used += (size_t) count;
        if (used >= sizeof(captured) - 1) break;
    }
    captured[used] = '\0';
    close(stdout_pipe[0]);

    ssize_t error_bytes;
    do { error_bytes = read(error_pipe[0], &exec_error, sizeof(exec_error)); }
    while (error_bytes < 0 && errno == EINTR);
    close(error_pipe[0]);

    pid_t waited;
    do { waited = waitpid(child, &status, 0); }
    while (waited < 0 && errno == EINTR);

    free(loader_env);
    (*env)->ReleaseStringUTFChars(env, executable_path, executable);
    (*env)->ReleaseStringUTFChars(env, loader_path, loader);

    if (waited != child || error_bytes < 0) {
        int saved = errno;
        snprintf(output, sizeof(output),
                 "PORTER_PROOT_INCONCLUSIVE\nCould not collect process result: %s\n%s",
                 strerror(saved), captured);
    } else if (error_bytes > 0) {
        snprintf(output, sizeof(output),
                 "PORTER_PROOT_EXEC_BLOCKED\nexecve failed: %s (errno=%d)\n%s",
                 strerror(exec_error), exec_error, captured);
    } else if (WIFEXITED(status) && WEXITSTATUS(status) == 0) {
        snprintf(output, sizeof(output), "PORTER_PROOT_START_OK\n%s", captured);
    } else if (WIFEXITED(status)) {
        snprintf(output, sizeof(output), "PORTER_PROOT_START_FAILED\nexit_code=%d\n%s",
                 WEXITSTATUS(status), captured);
    } else if (WIFSIGNALED(status)) {
        snprintf(output, sizeof(output), "PORTER_PROOT_START_FAILED\nsignal=%d\n%s",
                 WTERMSIG(status), captured);
    } else {
        snprintf(output, sizeof(output), "PORTER_PROOT_INCONCLUSIVE\nunknown child status\n%s", captured);
    }
    return (*env)->NewStringUTF(env, output);
}


/*
 * Runs Android's harmless toybox command through PRoot using an empty,
 * app-private rootfs and a bind mount of /system. This exercises PRoot's
 * syscall interception and guest-process launch path without downloading
 * a Linux distribution or modifying the device filesystem.
 */
JNIEXPORT jstring JNICALL
Java_com_ezequiel_porterstudio_NativeRuntimeProbeActivity_nativeProbeProotCommand(
        JNIEnv *env, jobject thiz, jstring executable_path, jstring loader_path,
        jstring rootfs_path, jstring temp_path) {
    (void) thiz;
    char output[6144];
    char captured[4096];
    size_t used = 0;
    int stdout_pipe[2], error_pipe[2];
    int exec_error = 0, status = 0;

    const char *executable = (*env)->GetStringUTFChars(env, executable_path, NULL);
    const char *loader = (*env)->GetStringUTFChars(env, loader_path, NULL);
    const char *rootfs = (*env)->GetStringUTFChars(env, rootfs_path, NULL);
    const char *temp = (*env)->GetStringUTFChars(env, temp_path, NULL);
    if (executable == NULL || loader == NULL || rootfs == NULL || temp == NULL) {
        if (executable != NULL) (*env)->ReleaseStringUTFChars(env, executable_path, executable);
        if (loader != NULL) (*env)->ReleaseStringUTFChars(env, loader_path, loader);
        if (rootfs != NULL) (*env)->ReleaseStringUTFChars(env, rootfs_path, rootfs);
        if (temp != NULL) (*env)->ReleaseStringUTFChars(env, temp_path, temp);
        return (*env)->NewStringUTF(env, "PORTER_PROOT_COMMAND_INCONCLUSIVE\nCould not read PRoot arguments.");
    }

    size_t env_size = strlen(loader) + sizeof("PROOT_LOADER=");
    size_t temp_env_size = strlen(temp) + sizeof("PROOT_TMP_DIR=");
    char *loader_env = malloc(env_size);
    char *temp_env = malloc(temp_env_size);
    if (loader_env == NULL || temp_env == NULL) {
        (*env)->ReleaseStringUTFChars(env, executable_path, executable);
        (*env)->ReleaseStringUTFChars(env, loader_path, loader);
        (*env)->ReleaseStringUTFChars(env, rootfs_path, rootfs);
        return (*env)->NewStringUTF(env, "PORTER_PROOT_COMMAND_INCONCLUSIVE\nCould not allocate environment.");
    }
    snprintf(loader_env, env_size, "PROOT_LOADER=%s", loader);
    snprintf(temp_env, temp_env_size, "PROOT_TMP_DIR=%s", temp);

    if (pipe(stdout_pipe) != 0) {
        int saved = errno;
        free(loader_env); free(temp_env);
        (*env)->ReleaseStringUTFChars(env, executable_path, executable);
        (*env)->ReleaseStringUTFChars(env, loader_path, loader);
        (*env)->ReleaseStringUTFChars(env, rootfs_path, rootfs);
        (*env)->ReleaseStringUTFChars(env, temp_path, temp);
        snprintf(output, sizeof(output), "PORTER_PROOT_COMMAND_INCONCLUSIVE\nstdout pipe failed: %s", strerror(saved));
        return (*env)->NewStringUTF(env, output);
    }
    if (pipe(error_pipe) != 0) {
        int saved = errno;
        close(stdout_pipe[0]); close(stdout_pipe[1]);
        free(loader_env);
        (*env)->ReleaseStringUTFChars(env, executable_path, executable);
        (*env)->ReleaseStringUTFChars(env, loader_path, loader);
        (*env)->ReleaseStringUTFChars(env, rootfs_path, rootfs);
        snprintf(output, sizeof(output), "PORTER_PROOT_COMMAND_INCONCLUSIVE\nerror pipe failed: %s", strerror(saved));
        return (*env)->NewStringUTF(env, output);
    }
    if (fcntl(error_pipe[1], F_SETFD, FD_CLOEXEC) == -1) {
        int saved = errno;
        close(stdout_pipe[0]); close(stdout_pipe[1]);
        close(error_pipe[0]); close(error_pipe[1]);
        free(loader_env);
        (*env)->ReleaseStringUTFChars(env, executable_path, executable);
        (*env)->ReleaseStringUTFChars(env, loader_path, loader);
        (*env)->ReleaseStringUTFChars(env, rootfs_path, rootfs);
        snprintf(output, sizeof(output), "PORTER_PROOT_COMMAND_INCONCLUSIVE\nfcntl failed: %s", strerror(saved));
        return (*env)->NewStringUTF(env, output);
    }

    pid_t child = fork();
    if (child < 0) {
        int saved = errno;
        close(stdout_pipe[0]); close(stdout_pipe[1]);
        close(error_pipe[0]); close(error_pipe[1]);
        free(loader_env);
        (*env)->ReleaseStringUTFChars(env, executable_path, executable);
        (*env)->ReleaseStringUTFChars(env, loader_path, loader);
        (*env)->ReleaseStringUTFChars(env, rootfs_path, rootfs);
        snprintf(output, sizeof(output), "PORTER_PROOT_COMMAND_UNAVAILABLE\nfork failed: %s", strerror(saved));
        return (*env)->NewStringUTF(env, output);
    }

    if (child == 0) {
        close(stdout_pipe[0]);
        close(error_pipe[0]);
        if (dup2(stdout_pipe[1], STDOUT_FILENO) < 0 ||
            dup2(stdout_pipe[1], STDERR_FILENO) < 0) {
            int saved = errno;
            (void) write(error_pipe[1], &saved, sizeof(saved));
            _exit(126);
        }
        close(stdout_pipe[1]);
        char *const argv[] = {
            (char *) "porter-proot",
            (char *) "-v", (char *) "2",
            (char *) "-r", (char *) rootfs,
            (char *) "-b", (char *) "/system:/system",
            (char *) "/system/bin/toybox",
            (char *) "true",
            NULL
        };
        char *const child_env[] = { loader_env, temp_env, (char *) "PATH=/system/bin", NULL };
        execve(executable, argv, child_env);
        int saved = errno;
        (void) write(error_pipe[1], &saved, sizeof(saved));
        _exit(127);
    }

    close(stdout_pipe[1]);
    close(error_pipe[1]);
    ssize_t count;
    while ((count = read(stdout_pipe[0], captured + used, sizeof(captured) - used - 1)) > 0) {
        used += (size_t) count;
        if (used >= sizeof(captured) - 1) break;
    }
    captured[used] = '\0';
    close(stdout_pipe[0]);

    ssize_t error_bytes;
    do { error_bytes = read(error_pipe[0], &exec_error, sizeof(exec_error)); }
    while (error_bytes < 0 && errno == EINTR);
    close(error_pipe[0]);

    pid_t waited;
    do { waited = waitpid(child, &status, 0); }
    while (waited < 0 && errno == EINTR);

    free(loader_env); free(temp_env);
    (*env)->ReleaseStringUTFChars(env, executable_path, executable);
    (*env)->ReleaseStringUTFChars(env, loader_path, loader);
    (*env)->ReleaseStringUTFChars(env, rootfs_path, rootfs);
    (*env)->ReleaseStringUTFChars(env, temp_path, temp);

    if (waited != child || error_bytes < 0) {
        int saved = errno;
        snprintf(output, sizeof(output),
                 "PORTER_PROOT_COMMAND_INCONCLUSIVE\nCould not collect process result: %s\n%s",
                 strerror(saved), captured);
    } else if (error_bytes > 0) {
        snprintf(output, sizeof(output),
                 "PORTER_PROOT_COMMAND_EXEC_BLOCKED\nexecve failed: %s (errno=%d)\n%s",
                 strerror(exec_error), exec_error, captured);
    } else if (WIFEXITED(status) && WEXITSTATUS(status) == 0) {
        snprintf(output, sizeof(output),
                 "PORTER_PROOT_COMMAND_OK\ncommand=/system/bin/toybox true\nexit_code=0\nrootfs=app-private empty rootfs\n%s",
                 captured);
    } else if (WIFEXITED(status)) {
        snprintf(output, sizeof(output),
                 "PORTER_PROOT_COMMAND_FAILED\nexit_code=%d\n%s",
                 WEXITSTATUS(status), captured);
    } else if (WIFSIGNALED(status)) {
        snprintf(output, sizeof(output),
                 "PORTER_PROOT_COMMAND_FAILED\nsignal=%d\n%s",
                 WTERMSIG(status), captured);
    } else {
        snprintf(output, sizeof(output),
                 "PORTER_PROOT_COMMAND_INCONCLUSIVE\nunknown child status\n%s", captured);
    }
    return (*env)->NewStringUTF(env, output);
}
