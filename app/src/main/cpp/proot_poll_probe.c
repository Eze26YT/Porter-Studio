// Freestanding AArch64 Linux ELF: validates poll readiness on an anonymous pipe under PRoot.
void *memcpy(void *destination, const void *source, unsigned long count) {
    volatile unsigned char *out = (volatile unsigned char *)destination;
    const volatile unsigned char *in = (const volatile unsigned char *)source;
    for (unsigned long i = 0; i < count; ++i) out[i] = in[i];
    return destination;
}

static const char message[] = "PORTER_POLL_READY_MESSAGE";
static const char success[] =
    "PORTER_PROOT_POLL_OK\n"
    "poll_timeout=ok\n"
    "poll_readiness=ok\n"
    "poll_revents=ok\n"
    "pipe_read=ok\n"
    "wait4=ok\n";

struct pollfd {
    int fd;
    short events;
    short revents;
};

struct timespec {
    long tv_sec;
    long tv_nsec;
};

static inline long sc1(long n, long a) {
    register long x0 __asm__("x0") = a;
    register long x8 __asm__("x8") = n;
    __asm__ volatile("svc 0" : "+r"(x0) : "r"(x8) : "memory");
    return x0;
}
static inline long sc3(long n, long a, long b, long c) {
    register long x0 __asm__("x0") = a;
    register long x1 __asm__("x1") = b;
    register long x2 __asm__("x2") = c;
    register long x8 __asm__("x8") = n;
    __asm__ volatile("svc 0" : "+r"(x0) : "r"(x1), "r"(x2), "r"(x8) : "memory");
    return x0;
}
static inline long sc4(long n, long a, long b, long c, long d) {
    register long x0 __asm__("x0") = a;
    register long x1 __asm__("x1") = b;
    register long x2 __asm__("x2") = c;
    register long x3 __asm__("x3") = d;
    register long x8 __asm__("x8") = n;
    __asm__ volatile("svc 0" : "+r"(x0) : "r"(x1), "r"(x2), "r"(x3), "r"(x8) : "memory");
    return x0;
}
static inline long sc5(long n, long a, long b, long c, long d, long e) {
    register long x0 __asm__("x0") = a;
    register long x1 __asm__("x1") = b;
    register long x2 __asm__("x2") = c;
    register long x3 __asm__("x3") = d;
    register long x4 __asm__("x4") = e;
    register long x8 __asm__("x8") = n;
    __asm__ volatile("svc 0" : "+r"(x0) : "r"(x1), "r"(x2), "r"(x3), "r"(x4), "r"(x8) : "memory");
    return x0;
}
static unsigned long len(const char *s) {
    unsigned long n = 0;
    while (s[n]) ++n;
    return n;
}
static void emit(const char *s) {
    (void)sc3(64, 1, (long)s, (long)len(s));
}
__attribute__((noreturn)) static void finish(long code) {
    (void)sc1(93, code);
    __builtin_unreachable();
}
__attribute__((noreturn)) void _start(void) {
    int fds[2] = {-1, -1};
    register long x0 __asm__("x0") = (long)fds;
    register long x1 __asm__("x1") = 0;
    register long x8 __asm__("x8") = 59; // pipe2
    __asm__ volatile("svc 0" : "+r"(x0) : "r"(x1), "r"(x8) : "memory");
    if (x0 < 0) { emit("PORTER_PROOT_POLL_FAIL\\npipe2\\n"); finish(1); }

    struct pollfd item = { fds[0], 1, 0 }; // POLLIN
    struct timespec no_wait = {0, 0};
    struct timespec wait_three_seconds = {3, 0};
    long ready = sc5(73, (long)&item, 1, (long)&no_wait, 0, 0); // ppoll with zero timeout
    if (ready != 0 || item.revents != 0) {
        emit("PORTER_PROOT_POLL_FAIL\\ninitial timeout mismatch\\n");
        finish(2);
    }

    const long child = sc5(220, 17, 0, 0, 0, 0); // clone(SIGCHLD)
    if (child < 0) { emit("PORTER_PROOT_POLL_FAIL\\nclone\\n"); finish(3); }
    if (child == 0) {
        (void)sc1(57, fds[0]);
        const long n = sc3(64, fds[1], (long)message, (long)(sizeof(message) - 1));
        (void)sc1(57, fds[1]);
        finish(n == (long)(sizeof(message) - 1) ? 0 : 31);
    }

    (void)sc1(57, fds[1]);
    item.revents = 0;
    ready = sc5(73, (long)&item, 1, (long)&wait_three_seconds, 0, 0); // ppoll timeout: 3 seconds
    if (ready != 1) {
        (void)sc1(57, fds[0]);
        emit("PORTER_PROOT_POLL_FAIL\\npoll did not report readiness\\n");
        finish(4);
    }
    if ((item.revents & 1) == 0) {
        (void)sc1(57, fds[0]);
        emit("PORTER_PROOT_POLL_FAIL\\nPOLLIN missing\\n");
        finish(5);
    }

    char received[64];
    const long n = sc3(63, fds[0], (long)received, sizeof(received));
    (void)sc1(57, fds[0]);
    if (n != (long)(sizeof(message) - 1)) {
        emit("PORTER_PROOT_POLL_FAIL\\nread length mismatch\\n");
        finish(6);
    }
    for (long i = 0; i < n; ++i) {
        if (received[i] != message[i]) {
            emit("PORTER_PROOT_POLL_FAIL\\nread content mismatch\\n");
            finish(7);
        }
    }

    int status = 0;
    const long waited = sc4(260, child, (long)&status, 0, 0);
    if (waited != child || (status & 0x7f) != 0 || ((status >> 8) & 0xff) != 0) {
        emit("PORTER_PROOT_POLL_FAIL\\nwait4 status invalid\\n");
        finish(8);
    }
    emit(success);
    finish(0);
}
