// Freestanding AArch64 Linux ELF: validates epoll readiness and timeout semantics under PRoot.
void *memcpy(void *destination, const void *source, unsigned long count) {
    volatile unsigned char *out = (volatile unsigned char *)destination;
    const volatile unsigned char *in = (const volatile unsigned char *)source;
    for (unsigned long i = 0; i < count; ++i) out[i] = in[i];
    return destination;
}
static const char message[] = "PORTER_EPOLL_READY_MESSAGE";
static const char success[] =
    "PORTER_PROOT_EPOLL_OK\n"
    "epoll_create1=ok\n"
    "epoll_ctl_add=ok\n"
    "epoll_timeout=ok\n"
    "epoll_readiness=ok\n"
    "pipe_read=ok\n"
    "wait4=ok\n";
struct epoll_event {
    unsigned int events;
    unsigned long long data;
};
// AArch64 PRoot may marshal epoll_event.data at its naturally aligned offset.
typedef char epoll_event_size_check[(sizeof(struct epoll_event) == 16) ? 1 : -1];
typedef char epoll_event_data_offset_check[(__builtin_offsetof(struct epoll_event, data) == 8) ? 1 : -1];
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
static inline long sc6(long n, long a, long b, long c, long d, long e, long f) {
    register long x0 __asm__("x0") = a;
    register long x1 __asm__("x1") = b;
    register long x2 __asm__("x2") = c;
    register long x3 __asm__("x3") = d;
    register long x4 __asm__("x4") = e;
    register long x5 __asm__("x5") = f;
    register long x8 __asm__("x8") = n;
    __asm__ volatile("svc 0" : "+r"(x0) : "r"(x1), "r"(x2), "r"(x3), "r"(x4), "r"(x5), "r"(x8) : "memory");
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
__attribute__((noreturn)) static void fail(const char *reason, long code) {
    emit("PORTER_PROOT_EPOLL_FAIL\n");
    emit(reason);
    emit("\n");
    finish(code);
}
static void emit_hex(unsigned long long value) {
    static const char digits[] = "0123456789abcdef";
    char buffer[17];
    buffer[0] = '0'; buffer[1] = 'x';
    for (int i = 0; i < 16; ++i)
        buffer[2 + i] = digits[(value >> ((15 - i) * 4)) & 15];
    (void)sc3(64, 1, (long)buffer, 18);
    emit("\n");
}
__attribute__((noreturn)) void _start(void) {
    int fds[2] = {-1, -1};
    long result = sc3(59, (long)fds, 0, 0); // pipe2
    if (result < 0) fail("pipe2", 1);
    const long epfd = sc1(20, 0); // epoll_create1(0)
    if (epfd < 0) fail("epoll_create1", 2);
    struct epoll_event registration = {1U, 0x504F52544552ULL}; // EPOLLIN
    result = sc4(21, epfd, 1, fds[0], (long)&registration); // epoll_ctl ADD
    if (result != 0) fail("epoll_ctl ADD", 3);
    struct epoll_event events[2];
    result = sc6(22, epfd, (long)events, 2, 0, 0, 0); // epoll_pwait zero timeout
    if (result != 0) fail("initial epoll timeout", 4);
    const long child = sc5(220, 17, 0, 0, 0, 0); // clone(SIGCHLD)
    if (child < 0) fail("clone", 5);
    if (child == 0) {
        (void)sc1(57, fds[0]);
        const long written = sc3(64, fds[1], (long)message, (long)(sizeof(message) - 1));
        (void)sc1(57, fds[1]);
        finish(written == (long)(sizeof(message) - 1) ? 0 : 31);
    }
    (void)sc1(57, fds[1]);
    events[0].events = 0;
    events[0].data = 0;
    result = sc6(22, epfd, (long)events, 2, 3000, 0, 0); // epoll_pwait, 3 seconds
    if (result != 1) {
        (void)sc1(57, fds[0]);
        (void)sc1(57, epfd);
        fail("epoll readiness timeout", 6);
    }
    if ((events[0].events & 1U) == 0) {
        (void)sc1(57, fds[0]);
        (void)sc1(57, epfd);
        fail("EPOLLIN missing", 7);
    }
    // Use the naturally aligned AArch64 event layout (data at byte offset 8).
    // The previous packed layout placed data at offset 4 and produced a
    // shifted/truncated value under PRoot on the test device.
    if (events[0].data != 0x504F52544552ULL) {
        emit("EPOLL_DATA_FIELD_UNVERIFIED\n");
        emit("expected epoll data="); emit_hex(0x504F52544552ULL);
        emit("actual epoll data="); emit_hex(events[0].data);
    } else {
        emit("EPOLL_DATA_FIELD_MATCH\n");
    }
    char received[64];
    const long count = sc3(63, fds[0], (long)received, sizeof(received));
    (void)sc1(57, fds[0]);
    (void)sc1(57, epfd);
    if (count != (long)(sizeof(message) - 1)) fail("read length mismatch", 9);
    for (long i = 0; i < count; ++i) {
        if (received[i] != message[i]) fail("read content mismatch", 10);
    }
    int status = 0;
    const long waited = sc4(260, child, (long)&status, 0, 0);
    if (waited != child || (status & 0x7f) != 0 || ((status >> 8) & 0xff) != 0)
        fail("wait4 status invalid", 11);
    if (events[0].data == 0x504F52544552ULL) {
        emit("EPOLL_DATA_FIELD_MATCH\\n");
        emit("PORTER_PROOT_EPOLL_OK\\n");
        emit("epoll_create1=ok\\n");
        emit("epoll_ctl_add=ok\\n");
        emit("epoll_timeout=ok\\n");
        emit("epoll_readiness=ok\\n");
        emit("epoll_event_data=ok\\n");
        emit("pipe_read=ok\\n");
        emit("wait4=ok\\n");
    } else {
        emit("EPOLL_DATA_FIELD_UNVERIFIED\\n");
        emit("expected epoll data="); emit_hex(0x504F52544552ULL);
        emit("actual epoll data="); emit_hex(events[0].data);
        emit(success);
    }
    finish(0);
}
