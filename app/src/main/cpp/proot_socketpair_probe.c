// Freestanding AArch64 ELF: bidirectional AF_UNIX socketpair IPC under PRoot.
// Freestanding replacement required because this guest is linked with -nostdlib.
void *memcpy(void *destination, const void *source, unsigned long count) {
    volatile unsigned char *out = (volatile unsigned char *)destination;
    const volatile unsigned char *in = (const volatile unsigned char *)source;
    for (unsigned long i = 0; i < count; ++i) out[i] = in[i];
    return destination;
}

static const char childMessage[] = "PORTER_SOCKETPAIR_CHILD_HELLO";
static const char parentMessage[] = "PORTER_SOCKETPAIR_PARENT_ACK";
static const char success[] =
    "PORTER_PROOT_SOCKETPAIR_OK\n"
    "socketpair=ok\n"
    "child_to_parent=ok\n"
    "parent_to_child=ok\n"
    "wait4=ok\n";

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
static inline void emit(const char *s, unsigned long n) { (void)sc3(64, 1, (long)s, n); }
__attribute__((noreturn)) static inline void finish(long code) {
    (void)sc1(93, code);
    __builtin_unreachable();
}
static unsigned long length(const char *s) {
    unsigned long n = 0;
    while (s[n]) ++n;
    return n;
}
static int write_all(long fd, const char *data, long count) {
    long done = 0;
    while (done < count) {
        long n = sc3(64, fd, (long)(data + done), count - done);
        if (n <= 0) return 0;
        done += n;
    }
    return 1;
}
static int read_all(long fd, char *data, long count) {
    long done = 0;
    while (done < count) {
        long n = sc3(63, fd, (long)(data + done), count - done);
        if (n <= 0) return 0;
        done += n;
    }
    return 1;
}
static int matches(const char *a, const char *b, long n) {
    for (long i = 0; i < n; ++i) if (a[i] != b[i]) return 0;
    return 1;
}
__attribute__((noreturn)) void _start(void) {
    int fds[2] = {-1, -1};
    // AArch64 Linux socketpair syscall 199; AF_UNIX=1, SOCK_STREAM=1.
    long created = sc4(199, 1, 1, 0, (long)fds);
    if (created < 0) {
        const char fail[] = "PORTER_PROOT_SOCKETPAIR_FAIL\nsocketpair syscall failed\n";
        emit(fail, length(fail));
        finish(1);
    }
    long child = sc5(220, 17, 0, 0, 0, 0);
    if (child < 0) {
        const char fail[] = "PORTER_PROOT_SOCKETPAIR_FAIL\nclone failed\n";
        emit(fail, length(fail));
        finish(2);
    }
    if (child == 0) {
        (void)sc1(57, fds[0]);
        long outSize = (long)(sizeof(childMessage) - 1);
        long inSize = (long)(sizeof(parentMessage) - 1);
        if (!write_all(fds[1], childMessage, outSize)) finish(31);
        char reply[64];
        if (!read_all(fds[1], reply, inSize)) finish(32);
        if (!matches(reply, parentMessage, inSize)) finish(33);
        (void)sc1(57, fds[1]);
        finish(0);
    }
    (void)sc1(57, fds[1]);
    long inSize = (long)(sizeof(childMessage) - 1);
    long outSize = (long)(sizeof(parentMessage) - 1);
    char incoming[64];
    if (!read_all(fds[0], incoming, inSize)) {
        (void)sc1(57, fds[0]);
        const char fail[] = "PORTER_PROOT_SOCKETPAIR_FAIL\nparent read failed\n";
        emit(fail, length(fail));
        finish(3);
    }
    if (!matches(incoming, childMessage, inSize)) {
        (void)sc1(57, fds[0]);
        const char fail[] = "PORTER_PROOT_SOCKETPAIR_FAIL\nchild message mismatch\n";
        emit(fail, length(fail));
        finish(4);
    }
    if (!write_all(fds[0], parentMessage, outSize)) {
        (void)sc1(57, fds[0]);
        const char fail[] = "PORTER_PROOT_SOCKETPAIR_FAIL\nparent write failed\n";
        emit(fail, length(fail));
        finish(5);
    }
    (void)sc1(57, fds[0]);
    int status = 0;
    long waited = sc4(260, child, (long)&status, 0, 0);
    if (waited != child || (status & 0x7f) != 0 || ((status >> 8) & 0xff) != 0) {
        const char fail[] = "PORTER_PROOT_SOCKETPAIR_FAIL\nchild wait status invalid\n";
        emit(fail, length(fail));
        finish(6);
    }
    emit(success, length(success));
    finish(0);
}
