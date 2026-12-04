#include <jni.h>
#include <stdio.h>
#include <string.h>
#include <sys/utsname.h>
#include <errno.h>
#include <sys/ptrace.h>
#include <sys/uio.h>
#include <linux/elf.h>
#include <sys/syscall.h>
#include <sys/wait.h>
#include <unistd.h>
#include <signal.h>
#include <fcntl.h>
#include <poll.h>
#include <sys/ioctl.h>
#include <termios.h>
#include <time.h>
#include <stdlib.h>
#include <stdint.h>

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
        _exit(127);    }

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
        (void) setpgid(0, 0); /* Keep the PRoot process tree in its own group for timeout cleanup. */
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
                 WTERMSIG(status), captured);    } else {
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
Java_com_ezequiel_porterstudio_NativeRuntimeProbeActivity_nativeProbeProotCommand(        JNIEnv *env, jobject thiz, jstring executable_path, jstring loader_path,
        jstring rootfs_path, jstring temp_path, jstring command_path,
        jstring command_arg, jboolean bind_system) {
    (void) thiz;
    /* Keep the end of verbose PRoot diagnostics: the decisive linker error
       is emitted after many path-translation lines. Always drain the pipe. */
    char output[18432];
    char captured[16384];
    size_t used = 0;
    size_t dropped = 0;
    int stdout_pipe[2], error_pipe[2];
    int exec_error = 0, status = 0;
    int timed_out = 0;

    const char *executable = (*env)->GetStringUTFChars(env, executable_path, NULL);
    const char *loader = (*env)->GetStringUTFChars(env, loader_path, NULL);
    const char *rootfs = (*env)->GetStringUTFChars(env, rootfs_path, NULL);
    const char *temp = (*env)->GetStringUTFChars(env, temp_path, NULL);
    const char *command = (*env)->GetStringUTFChars(env, command_path, NULL);
    const char *argument = command_arg == NULL ? NULL : (*env)->GetStringUTFChars(env, command_arg, NULL);
    if (executable == NULL || loader == NULL || rootfs == NULL || temp == NULL ||
        command == NULL || (command_arg != NULL && argument == NULL)) {
        if (executable != NULL) (*env)->ReleaseStringUTFChars(env, executable_path, executable);
        if (loader != NULL) (*env)->ReleaseStringUTFChars(env, loader_path, loader);
        if (rootfs != NULL) (*env)->ReleaseStringUTFChars(env, rootfs_path, rootfs);
        if (temp != NULL) (*env)->ReleaseStringUTFChars(env, temp_path, temp);
        if (command != NULL) (*env)->ReleaseStringUTFChars(env, command_path, command);
        if (argument != NULL) (*env)->ReleaseStringUTFChars(env, command_arg, argument);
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
        (*env)->ReleaseStringUTFChars(env, temp_path, temp);
        (*env)->ReleaseStringUTFChars(env, command_path, command);
        if (argument != NULL) (*env)->ReleaseStringUTFChars(env, command_arg, argument);
        free(loader_env); free(temp_env);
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
        char *argv[20];
        int ai = 0;
        argv[ai++] = (char *) "porter-proot";
        argv[ai++] = (char *) "-0"; /* Simulate root inside Debian so dpkg/apt can manage packages. */
        argv[ai++] = (char *) "-l"; /* Emulate hard links as symlinks on Android app-private storage. */
        /* Keep normal command output clean: verbose PRoot tracing can flood
           the bounded capture buffer and truncate the JSON emitted by Rizin. */
        argv[ai++] = (char *) "-r";
        argv[ai++] = (char *) rootfs;
        if (bind_system == JNI_TRUE) {
            argv[ai++] = (char *) "-b";
            argv[ai++] = (char *) "/system:/system";
            /* Modern Android may resolve linker64 through /apex/com.android.runtime. */
            argv[ai++] = (char *) "-b";
            argv[ai++] = (char *) "/apex:/apex";
            argv[ai++] = (char *) "-b";
            argv[ai++] = (char *) "/dev:/dev";
            argv[ai++] = (char *) "-b";
            argv[ai++] = (char *) "/proc:/proc";
        }
        argv[ai++] = (char *) command;
        if (argument != NULL && argument[0] != '\0')
            argv[ai++] = (char *) argument;
        argv[ai] = NULL;
        char *const child_env[] = { loader_env, temp_env, (char *) "PATH=/system/bin", NULL };
        execve(executable, argv, child_env);
        int saved = errno;
        (void) write(error_pipe[1], &saved, sizeof(saved));
        _exit(127);
    }

    (void) setpgid(child, child);
    close(stdout_pipe[1]);
    close(error_pipe[1]);
    char read_buffer[2048];
    ssize_t count;
    struct pollfd output_event = { .fd = stdout_pipe[0], .events = POLLIN | POLLHUP };
    for (;;) {
        int poll_result = poll(&output_event, 1, 30000);
        if (poll_result == 0) {
            timed_out = 1;
            break;
        }
        if (poll_result < 0) {
            if (errno == EINTR) continue;
            break;
        }
        count = read(stdout_pipe[0], read_buffer, sizeof(read_buffer));        if (count <= 0) {
            if (count < 0 && errno == EINTR) continue;
            break;
        }
        size_t incoming = (size_t) count;
        size_t capacity = sizeof(captured) - 1;
        if (incoming >= capacity) {
            dropped += used + incoming - capacity;
            memcpy(captured, read_buffer + incoming - capacity, capacity);
            used = capacity;
        } else {
            if (used + incoming > capacity) {
                size_t remove = used + incoming - capacity;
                memmove(captured, captured + remove, used - remove);
                used -= remove;
                dropped += remove;
            }
            memcpy(captured + used, read_buffer, incoming);
            used += incoming;
        }
    }
    if (timed_out) {
        /* Kill PRoot and any guest descendants that inherited the output pipe. */
        (void) kill(-child, SIGKILL);
        (void) kill(child, SIGKILL);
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
    (*env)->ReleaseStringUTFChars(env, command_path, command);
    if (argument != NULL) (*env)->ReleaseStringUTFChars(env, command_arg, argument);

    if (timed_out) {
        snprintf(output, sizeof(output),
                 "PORTER_PROOT_COMMAND_TIMEOUT\ntimeout_seconds=30\ndiagnostic_bytes_omitted=%zu\n%s",
                 dropped, captured);
    } else if (waited != child || error_bytes < 0) {
        int saved = errno;
        snprintf(output, sizeof(output),
                 "PORTER_PROOT_COMMAND_INCONCLUSIVE\nCould not collect process result: %s\ndiagnostic_bytes_omitted=%zu\n%s",
                 strerror(saved), dropped, captured);
    } else if (error_bytes > 0) {
        snprintf(output, sizeof(output),
                 "PORTER_PROOT_COMMAND_EXEC_BLOCKED\nexecve failed: %s (errno=%d)\ndiagnostic_bytes_omitted=%zu\n%s",
                 strerror(exec_error), exec_error, dropped, captured);
    } else if (WIFEXITED(status) && WEXITSTATUS(status) == 0) {
        snprintf(output, sizeof(output),
                 "PORTER_PROOT_COMMAND_OK\ncommand=%s\nexit_code=0\nrootfs=app-private laboratory rootfs\ndiagnostic_bytes_omitted=%zu\n%s",
                 command, dropped, captured);
    } else if (WIFEXITED(status)) {
        snprintf(output, sizeof(output),
                 "PORTER_PROOT_COMMAND_FAILED\nexit_code=%d\ndiagnostic_bytes_omitted=%zu\n%s",
                 WEXITSTATUS(status), dropped, captured);
    } else if (WIFSIGNALED(status)) {
        snprintf(output, sizeof(output),
                 "PORTER_PROOT_COMMAND_FAILED\nsignal=%d\ndiagnostic_bytes_omitted=%zu\n%s",
                 WTERMSIG(status), dropped, captured);
    } else {
        snprintf(output, sizeof(output),
                 "PORTER_PROOT_COMMAND_INCONCLUSIVE\nunknown child status\ndiagnostic_bytes_omitted=%zu\n%s", dropped, captured);
    }
    return (*env)->NewStringUTF(env, output);
}


/*
 * Checks the ARM64 ptrace operations PRoot actually relies on:
 * syscall-stop, GETREGSET(NT_PRSTATUS), and GET/SETREGSET(NT_ARM_SYSTEM_CALL).
 * The child repeatedly enters getpid() so the tracer can observe a syscall stop.
 */
JNIEXPORT jstring JNICALL
Java_com_ezequiel_porterstudio_NativeRuntimeProbeActivity_nativeProbePtraceAdvanced(
        JNIEnv *env, jobject thiz) {
    (void) thiz;
    char output[768];
    int status = 0;
    int stage = 0;
    int saved = 0;
    pid_t child = fork();

    if (child < 0) {
        snprintf(output, sizeof(output),
                 "PORTER_PTRACE_ADVANCED_UNAVAILABLE\nfork failed: %s (errno=%d)",
                 strerror(errno), errno);
        return (*env)->NewStringUTF(env, output);
    }
    if (child == 0) {
        for (;;) (void) syscall(SYS_getpid);
    }

    if (ptrace(PTRACE_ATTACH, child, NULL, NULL) != 0) {
        saved = errno; stage = 1; goto failed;
    }
    do { if (waitpid(child, &status, 0) < 0 && errno == EINTR) continue; else break; } while (1);
    if (!WIFSTOPPED(status)) { saved = EPROTO; stage = 2; goto failed; }

    if (ptrace(PTRACE_SETOPTIONS, child, NULL, (void *) (uintptr_t) PTRACE_O_TRACESYSGOOD) != 0) {
        saved = errno; stage = 3; goto failed;
    }
    if (ptrace(PTRACE_SYSCALL, child, NULL, NULL) != 0) {
        saved = errno; stage = 4; goto failed;
    }
    do { if (waitpid(child, &status, 0) < 0 && errno == EINTR) continue; else break; } while (1);
    if (!WIFSTOPPED(status) || WSTOPSIG(status) != (SIGTRAP | 0x80)) {
        saved = EPROTO; stage = 5; goto failed;
    }

    {
        unsigned char registers[1024];
        struct iovec regs_iov = { .iov_base = registers, .iov_len = sizeof(registers) };
        if (ptrace(PTRACE_GETREGSET, child, (void *) (uintptr_t) NT_PRSTATUS, &regs_iov) != 0) {
            saved = errno; stage = 6; goto failed;
        }
    }

    {
        int syscall_number = 0;
        struct iovec syscall_iov = { .iov_base = &syscall_number, .iov_len = sizeof(syscall_number) };
        if (ptrace(PTRACE_GETREGSET, child, (void *) (uintptr_t) NT_ARM_SYSTEM_CALL, &syscall_iov) != 0) {
            saved = errno; stage = 7; goto failed;
        }
        if (syscall_iov.iov_len != sizeof(syscall_number)) {
            saved = EPROTO; stage = 8; goto failed;
        }
        if (ptrace(PTRACE_SETREGSET, child, (void *) (uintptr_t) NT_ARM_SYSTEM_CALL, &syscall_iov) != 0) {
            saved = errno; stage = 9; goto failed;
        }
    }

    (void) ptrace(PTRACE_DETACH, child, NULL, NULL);
    kill(child, SIGKILL);
    while (waitpid(child, &status, 0) < 0 && errno == EINTR) {}
    snprintf(output, sizeof(output),
             "PORTER_PTRACE_ADVANCED_OK\nPTRACE_SYSCALL=OK\nPTRACE_GETREGSET_NT_PRSTATUS=OK\nPTRACE_GETREGSET_NT_ARM_SYSTEM_CALL=OK\nPTRACE_SETREGSET_NT_ARM_SYSTEM_CALL=OK");
    return (*env)->NewStringUTF(env, output);
failed:
    (void) ptrace(PTRACE_DETACH, child, NULL, NULL);
    kill(child, SIGKILL);
    while (waitpid(child, &status, 0) < 0 && errno == EINTR) {}
    snprintf(output, sizeof(output),
             "PORTER_PTRACE_ADVANCED_FAILED\nstage=%d\nerrno=%d\nerror=%s",
             stage, saved, strerror(saved));
    return (*env)->NewStringUTF(env, output);
}


/* Public JNI entry point for the Debian terminal. It reuses the same
 * bounded, diagnostic-capturing PRoot runner exercised by native probes. */
JNIEXPORT jstring JNICALL
Java_com_ezequiel_porterstudio_DebianTerminalActivity_nativeRunCommand(
        JNIEnv *env, jobject thiz, jstring executable_path, jstring loader_path,
        jstring rootfs_path, jstring temp_path, jstring command_path,
        jstring command_arg, jboolean bind_system) {
    return Java_com_ezequiel_porterstudio_NativeRuntimeProbeActivity_nativeProbeProotCommand(
            env, thiz, executable_path, loader_path, rootfs_path, temp_path,
            command_path, command_arg, bind_system);
}


/* Persistent interactive PRoot session backed by a real Android PTY. */
static int porter_session_master = -1;
static pid_t porter_session_pid = -1;

JNIEXPORT jint JNICALL
Java_com_ezequiel_porterstudio_DebianTerminalActivity_nativeStartSession(
        JNIEnv *env, jobject thiz, jstring executable_path, jstring loader_path,
        jstring rootfs_path, jstring temp_path) {
    (void) thiz;
    if (porter_session_master >= 0 || porter_session_pid > 0) return -1;

    const char *executable = (*env)->GetStringUTFChars(env, executable_path, NULL);
    const char *loader = (*env)->GetStringUTFChars(env, loader_path, NULL);
    const char *rootfs = (*env)->GetStringUTFChars(env, rootfs_path, NULL);
    const char *temp = (*env)->GetStringUTFChars(env, temp_path, NULL);
    if (!executable || !loader || !rootfs || !temp) {
        if (executable) (*env)->ReleaseStringUTFChars(env, executable_path, executable);
        if (loader) (*env)->ReleaseStringUTFChars(env, loader_path, loader);
        if (rootfs) (*env)->ReleaseStringUTFChars(env, rootfs_path, rootfs);
        if (temp) (*env)->ReleaseStringUTFChars(env, temp_path, temp);
        return -2;
    }

    int master = posix_openpt(O_RDWR | O_NOCTTY | O_CLOEXEC);
    if (master < 0 || grantpt(master) != 0 || unlockpt(master) != 0) {
        if (master >= 0) close(master);
        (*env)->ReleaseStringUTFChars(env, executable_path, executable);
        (*env)->ReleaseStringUTFChars(env, loader_path, loader);
        (*env)->ReleaseStringUTFChars(env, rootfs_path, rootfs);
        (*env)->ReleaseStringUTFChars(env, temp_path, temp);
        return -3;
    }
    char *slave_name = ptsname(master);
    if (!slave_name) {
        close(master);
        (*env)->ReleaseStringUTFChars(env, executable_path, executable);
        (*env)->ReleaseStringUTFChars(env, loader_path, loader);
        (*env)->ReleaseStringUTFChars(env, rootfs_path, rootfs);
        (*env)->ReleaseStringUTFChars(env, temp_path, temp);
        return -4;
    }

    size_t loader_size = strlen(loader) + sizeof("PROOT_LOADER=");
    size_t temp_size = strlen(temp) + sizeof("PROOT_TMP_DIR=");
    char *loader_env = malloc(loader_size);
    char *temp_env = malloc(temp_size);
    if (!loader_env || !temp_env) {
        free(loader_env); free(temp_env); close(master);
        (*env)->ReleaseStringUTFChars(env, executable_path, executable);
        (*env)->ReleaseStringUTFChars(env, loader_path, loader);
        (*env)->ReleaseStringUTFChars(env, rootfs_path, rootfs);
        (*env)->ReleaseStringUTFChars(env, temp_path, temp);
        return -5;
    }
    snprintf(loader_env, loader_size, "PROOT_LOADER=%s", loader);
    snprintf(temp_env, temp_size, "PROOT_TMP_DIR=%s", temp);

    pid_t child = fork();
    if (child == 0) {
        (void) setsid();
        close(master);
        int slave = open(slave_name, O_RDWR);
        if (slave < 0) _exit(126);
        (void) ioctl(slave, TIOCSCTTY, 0);
        (void) dup2(slave, STDIN_FILENO);
        (void) dup2(slave, STDOUT_FILENO);
        (void) dup2(slave, STDERR_FILENO);
        if (slave > STDERR_FILENO) close(slave);

        char *argv[24];
        int ai = 0;
        argv[ai++] = (char *) "porter-proot";
        argv[ai++] = (char *) "-0"; /* Simulate root inside Debian; Android itself remains unrooted. */
        argv[ai++] = (char *) "-l"; /* Emulate hard links as symlinks on Android app-private storage. */
        argv[ai++] = (char *) "-r";
        argv[ai++] = (char *) rootfs;
        argv[ai++] = (char *) "-b";
        argv[ai++] = (char *) "/system:/system";
        argv[ai++] = (char *) "-b";
        argv[ai++] = (char *) "/apex:/apex";
        argv[ai++] = (char *) "-b";
        argv[ai++] = (char *) "/dev:/dev";
        argv[ai++] = (char *) "-b";
        argv[ai++] = (char *) "/proc:/proc";
        argv[ai++] = (char *) "-w";
        argv[ai++] = (char *) "/root";
        argv[ai++] = (char *) "/bin/sh";
        argv[ai++] = (char *) "-i";
        argv[ai] = NULL;

        char *const child_env[] = {
            loader_env, temp_env,
            (char *) "HOME=/root", (char *) "USER=root",
            (char *) "LOGNAME=root",
            (char *) "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
            (char *) "TERM=xterm-256color", (char *) "LANG=C.UTF-8", NULL
        };
        execve(executable, argv, child_env);
        _exit(127);
    }

    int saved = errno;
    free(loader_env); free(temp_env);
    (*env)->ReleaseStringUTFChars(env, executable_path, executable);
    (*env)->ReleaseStringUTFChars(env, loader_path, loader);
    (*env)->ReleaseStringUTFChars(env, rootfs_path, rootfs);
    (*env)->ReleaseStringUTFChars(env, temp_path, temp);

    if (child < 0) {
        close(master);
        errno = saved;
        return -6;
    }
    porter_session_master = master;
    porter_session_pid = child;
    (void) fcntl(master, F_SETFL, fcntl(master, F_GETFL, 0) | O_NONBLOCK);
    return master;
}

JNIEXPORT jstring JNICALL
Java_com_ezequiel_porterstudio_DebianTerminalActivity_nativeReadSession(
        JNIEnv *env, jobject thiz, jint fd, jint timeout_ms) {
    (void) thiz;
    if (fd < 0 || fd != porter_session_master) return (*env)->NewStringUTF(env, "");
    struct pollfd item = { .fd = fd, .events = POLLIN | POLLHUP, .revents = 0 };
    int ready;
    do { ready = poll(&item, 1, timeout_ms < 0 ? 0 : timeout_ms); }    while (ready < 0 && errno == EINTR);
    if (ready <= 0) return (*env)->NewStringUTF(env, "");
    char buffer[4096];
    ssize_t count = read(fd, buffer, sizeof(buffer) - 1);
    if (count <= 0) return (*env)->NewStringUTF(env, "");
    buffer[count] = '\0';
    return (*env)->NewStringUTF(env, buffer);
}

JNIEXPORT jint JNICALL
Java_com_ezequiel_porterstudio_DebianTerminalActivity_nativeWriteSession(
        JNIEnv *env, jobject thiz, jint fd, jstring text) {
    (void) thiz;
    if (fd < 0 || fd != porter_session_master) return -1;
    const char *value = (*env)->GetStringUTFChars(env, text, NULL);
    if (!value) return -2;
    size_t length = strlen(value), offset = 0;
    while (offset < length) {
        ssize_t count = write(fd, value + offset, length - offset);
        if (count < 0 && errno == EINTR) continue;
        if (count <= 0) {
            (*env)->ReleaseStringUTFChars(env, text, value);
            return -3;
        }
        offset += (size_t) count;
    }
    (*env)->ReleaseStringUTFChars(env, text, value);
    return (jint) offset;
}

JNIEXPORT void JNICALL
Java_com_ezequiel_porterstudio_DebianTerminalActivity_nativeCloseSession(
        JNIEnv *env, jobject thiz, jint fd) {
    (void) env; (void) thiz;
    if (fd < 0 || fd != porter_session_master) return;
    close(porter_session_master);
    porter_session_master = -1;
    if (porter_session_pid > 0) {
        (void) kill(-porter_session_pid, SIGHUP);
        (void) kill(porter_session_pid, SIGTERM);
        int status = 0;
        pid_t waited = waitpid(porter_session_pid, &status, WNOHANG);
        if (waited == 0) {
            (void) kill(-porter_session_pid, SIGKILL);
            (void) kill(porter_session_pid, SIGKILL);
            while (waitpid(porter_session_pid, &status, 0) < 0 && errno == EINTR) {}
        }
        porter_session_pid = -1;
    }
}

/* Rizin/Ghidra UI runner: execute an app-generated script inside the installed Debian rootfs. */
JNIEXPORT jstring JNICALL
Java_com_ezequiel_porterstudio_RizinGhidraActivity_nativeRunCommand(
        JNIEnv *env, jobject thiz, jstring executable_path, jstring loader_path,
        jstring rootfs_path, jstring temp_path, jstring command_path,
        jstring command_arg, jboolean bind_system) {
    return Java_com_ezequiel_porterstudio_NativeRuntimeProbeActivity_nativeProbeProotCommand(
            env, thiz, executable_path, loader_path, rootfs_path, temp_path,
            command_path, command_arg, bind_system);
}