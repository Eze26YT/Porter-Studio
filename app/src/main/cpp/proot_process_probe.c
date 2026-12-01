// Freestanding AArch64 Linux ELF: validates child creation, PID relationships and wait status under PRoot.
static const char child_ok[] = "PORTER_PROOT_PROCESS_CHILD_OK\n";
static const char success[] =
    "PORTER_PROOT_PROCESS_OK\n"
    "clone_child=ok\n"
    "getpid_getppid=ok\n"
    "wait4=ok\n"
    "child_exit_status=23\n";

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
    const long parent_pid = syscall1(172, 0); // getpid
    if (parent_pid <= 0) {
        emit("PORTER_PROOT_PROCESS_FAIL\ngetpid failed\n", length("PORTER_PROOT_PROCESS_FAIL\ngetpid failed\n"));
        finish(1);
    }

    // AArch64 has clone rather than a separate fork syscall. SIGCHLD gives fork-like semantics.
    const long child_pid = syscall5(220, 17, 0, 0, 0, 0);
    if (child_pid < 0) {
        emit("PORTER_PROOT_PROCESS_FAIL\nclone failed\n", length("PORTER_PROOT_PROCESS_FAIL\nclone failed\n"));
        finish(2);
    }
    if (child_pid == 0) {
        const long actual_pid = syscall1(172, 0);
        const long actual_parent = syscall1(173, 0); // getppid
        if (actual_pid <= 0 || actual_parent != parent_pid) {
            emit("PORTER_PROOT_PROCESS_CHILD_FAIL\nchild PID relationship failed\n",
                 length("PORTER_PROOT_PROCESS_CHILD_FAIL\nchild PID relationship failed\n"));
            finish(31);
        }
        emit(child_ok, length(child_ok));
        finish(23);
    }

    int status = 0;
    const long waited = syscall4(260, child_pid, (long)&status, 0, 0); // wait4
    if (waited != child_pid) {
        emit("PORTER_PROOT_PROCESS_FAIL\nwait4 did not return child PID\n",
             length("PORTER_PROOT_PROCESS_FAIL\nwait4 did not return child PID\n"));
        finish(3);
    }
    if ((status & 0x7f) != 0 || ((status >> 8) & 0xff) != 23) {
        emit("PORTER_PROOT_PROCESS_FAIL\nchild exit status was not 23\n",
             length("PORTER_PROOT_PROCESS_FAIL\nchild exit status was not 23\n"));
        finish(4);
    }
    emit(success, length(success));
    finish(0);
}
