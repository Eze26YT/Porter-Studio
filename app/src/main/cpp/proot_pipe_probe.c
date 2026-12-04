// Freestanding implementation required by compiler-generated aggregate copies.
void *memcpy(void *destination, const void *source, unsigned long count) {
    volatile unsigned char *out = (volatile unsigned char *)destination;
    const volatile unsigned char *in = (const volatile unsigned char *)source;
    for (unsigned long i = 0; i < count; ++i) out[i] = in[i];
    return destination;
}

// Freestanding AArch64 Linux ELF: validates anonymous pipe IPC between PRoot child processes.
static const char message[] = "PORTER_PIPE_MESSAGE_FROM_CHILD";
static const char success[] =
    "PORTER_PROOT_PIPE_OK\n"
    "pipe2=ok\n"
    "child_write=ok\n"
    "parent_read=ok\n"
    "pipe_eof=ok\n"
    "wait4=ok\n";

static inline long syscall1(long n, long a) {
    register long x0 __asm__("x0") = a;
    register long x8 __asm__("x8") = n;
    __asm__ volatile("svc 0" : "+r"(x0) : "r"(x8) : "memory");
    return x0;
}
static inline long syscall3(long n, long a, long b, long c) {
    register long x0 __asm__("x0") = a;
    register long x1 __asm__("x1") = b;
    register long x2 __asm__("x2") = c;
    register long x8 __asm__("x8") = n;
    __asm__ volatile("svc 0" : "+r"(x0) : "r"(x1), "r"(x2), "r"(x8) : "memory");
    return x0;
}
static inline long syscall4(long n, long a, long b, long c, long d) {
    register long x0 __asm__("x0") = a;
    register long x1 __asm__("x1") = b;
    register long x2 __asm__("x2") = c;
    register long x3 __asm__("x3") = d;
    register long x8 __asm__("x8") = n;
    __asm__ volatile("svc 0" : "+r"(x0) : "r"(x1), "r"(x2), "r"(x3), "r"(x8) : "memory");
    return x0;
}
static inline long syscall5(long n, long a, long b, long c, long d, long e) {
    register long x0 __asm__("x0") = a;
    register long x1 __asm__("x1") = b;
    register long x2 __asm__("x2") = c;
    register long x3 __asm__("x3") = d;
    register long x4 __asm__("x4") = e;
    register long x8 __asm__("x8") = n;
    __asm__ volatile("svc 0" : "+r"(x0) : "r"(x1), "r"(x2), "r"(x3), "r"(x4), "r"(x8) : "memory");
    return x0;
}
static inline void emit(const char *s, unsigned long n) {
    (void)syscall3(64, 1, (long)s, n);
}
__attribute__((noreturn)) static inline void finish(long code) {
    (void)syscall1(93, code);
    __builtin_unreachable();
}
static unsigned long length(const char *s) {
    unsigned long n = 0;
    while (s[n]) ++n;
    return n;
}
__attribute__((noreturn)) void _start(void) {
    int fds[2] = {-1, -1};
    // pipe2 is syscall 59 on AArch64; flags=0 gives ordinary blocking pipe semantics.
    register long x0 __asm__("x0") = (long)fds;
    register long x1 __asm__("x1") = 0;
    register long x8 __asm__("x8") = 59;
    __asm__ volatile("svc 0" : "+r"(x0) : "r"(x1), "r"(x8) : "memory");
    if (x0 < 0) {
        const char fail[] = "PORTER_PROOT_PIPE_FAIL\npipe2 failed\n";
        emit(fail, length(fail));
        finish(1);
    }

    const long child = syscall5(220, 17, 0, 0, 0, 0); // clone(SIGCHLD)
    if (child < 0) {
        const char fail[] = "PORTER_PROOT_PIPE_FAIL\nclone failed\n";
        emit(fail, length(fail));
        finish(2);
    }
    if (child == 0) {
        (void)syscall1(57, fds[0]); // close read end
        const long written = syscall3(64, fds[1], (long)message, (long)(sizeof(message) - 1));
        (void)syscall1(57, fds[1]);
        if (written != (long)(sizeof(message) - 1)) finish(31);
        finish(0);
    }

    (void)syscall1(57, fds[1]); // parent closes write end so EOF is observable
    char received[64];
    long total = 0;
    for (;;) {
        const long n = syscall3(63, fds[0], (long)(received + total), (long)(sizeof(received) - (unsigned long)total));
        if (n < 0) {
            (void)syscall1(57, fds[0]);
            const char fail[] = "PORTER_PROOT_PIPE_FAIL\nread failed\n";
            emit(fail, length(fail));
            finish(3);
        }
        if (n == 0) break;
        total += n;
        if (total > (long)sizeof(received)) {
            (void)syscall1(57, fds[0]);
            const char fail[] = "PORTER_PROOT_PIPE_FAIL\nmessage too large\n";
            emit(fail, length(fail));
            finish(4);
        }
    }
    (void)syscall1(57, fds[0]);

    if (total != (long)(sizeof(message) - 1)) {
        const char fail[] = "PORTER_PROOT_PIPE_FAIL\nmessage length mismatch\n";
        emit(fail, length(fail));
        finish(5);
    }
    for (long i = 0; i < total; ++i) {
        if (received[i] != message[i]) {
            const char fail[] = "PORTER_PROOT_PIPE_FAIL\nmessage content mismatch\n";
            emit(fail, length(fail));
            finish(6);
        }
    }

    int status = 0;
    const long waited = syscall4(260, child, (long)&status, 0, 0);
    if (waited != child || (status & 0x7f) != 0 || ((status >> 8) & 0xff) != 0) {
        const char fail[] = "PORTER_PROOT_PIPE_FAIL\nchild wait status invalid\n";
        emit(fail, length(fail));
        finish(7);
    }
    emit(success, length(success));
    finish(0);
}
