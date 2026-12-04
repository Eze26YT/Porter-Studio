// Freestanding implementation required by compiler-generated aggregate copies.
void *memcpy(void *destination, const void *source, unsigned long count) {
    volatile unsigned char *out = (volatile unsigned char *)destination;
    const volatile unsigned char *in = (const volatile unsigned char *)source;
    for (unsigned long i = 0; i < count; ++i) out[i] = in[i];
    return destination;
}

// Freestanding AArch64 Linux ELF: validates kill(SIGTERM) delivery to a child under PRoot.
static const char child_ready[] = "PORTER_PROOT_SIGNAL_CHILD_READY\n";
static const char success[] =
    "PORTER_PROOT_SIGNAL_OK\n"
    "clone_child=ok\n"
    "kill_sigterm=ok\n"
    "wait4_signal_status=ok\n"
    "terminating_signal=15\n";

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
    const long child_pid = syscall5(220, 17, 0, 0, 0, 0); // clone(SIGCHLD)
    if (child_pid < 0) {
        const char fail[] = "PORTER_PROOT_SIGNAL_FAIL\nclone failed\n";
        emit(fail, length(fail));
        finish(1);
    }
    if (child_pid == 0) {
        const long self = syscall1(172, 0); // getpid
        emit(child_ready, length(child_ready));
        const long killed = syscall3(129, self, 15, 0); // kill(self, SIGTERM)
        if (killed < 0) {
            const char fail[] = "PORTER_PROOT_SIGNAL_CHILD_FAIL\nkill(SIGTERM) failed\n";
            emit(fail, length(fail));
            finish(41);
        }
        // SIGTERM should terminate this process before this fallback executes.
        finish(42);
    }

    int status = 0;
    const long waited = syscall4(260, child_pid, (long)&status, 0, 0); // wait4
    if (waited != child_pid) {
        const char fail[] = "PORTER_PROOT_SIGNAL_FAIL\nwait4 did not return child PID\n";
        emit(fail, length(fail));
        finish(2);
    }
    if ((status & 0x7f) != 15 || (status & 0x80) != 0) {
        const char fail[] = "PORTER_PROOT_SIGNAL_FAIL\nchild was not terminated by SIGTERM\n";
        emit(fail, length(fail));
        finish(3);
    }
    emit(success, length(success));
    finish(0);
}
