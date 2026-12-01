// Freestanding ARM64 guest: tests file creation, write, seek, read, compare and unlink under PRoot.
static const char path[] = "/porter-proot-io-probe.txt";
static const char payload[] = "Porter Studio filesystem syscall probe";
static const char success[] = "PORTER_PROOT_FILESYSTEM_IO_OK\ncreate=ok\nwrite=ok\nreadback=ok\nunlink=ok\n";
static const char fail_open[] = "PORTER_PROOT_FILESYSTEM_IO_FAIL\nopenat failed\n";
static const char fail_write[] = "PORTER_PROOT_FILESYSTEM_IO_FAIL\nwrite failed\n";
static const char fail_seek[] = "PORTER_PROOT_FILESYSTEM_IO_FAIL\nlseek failed\n";
static const char fail_read[] = "PORTER_PROOT_FILESYSTEM_IO_FAIL\nread failed\n";
static const char fail_compare[] = "PORTER_PROOT_FILESYSTEM_IO_FAIL\nreadback mismatch\n";
static const char fail_unlink[] = "PORTER_PROOT_FILESYSTEM_IO_FAIL\nunlinkat failed\n";

static inline long syscall3(long n, long a, long b, long c) {
    register long x0 __asm__("x0") = a;
    register long x1 __asm__("x1") = b;
    register long x2 __asm__("x2") = c;
    register long x8 __asm__("x8") = n;
    __asm__ volatile("svc 0" : "+r"(x0) : "r"(x1), "r"(x2), "r"(x8) : "memory");
    return x0;
}
static inline long syscall1(long n, long a) {
    register long x0 __asm__("x0") = a;
    register long x8 __asm__("x8") = n;
    __asm__ volatile("svc 0" : "+r"(x0) : "r"(x8) : "memory");
    return x0;
}
static inline long syscall2(long n, long a, long b) {
    register long x0 __asm__("x0") = a;
    register long x1 __asm__("x1") = b;
    register long x8 __asm__("x8") = n;
    __asm__ volatile("svc 0" : "+r"(x0) : "r"(x1), "r"(x8) : "memory");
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
static inline void emit(const char *s, unsigned long n) {
    (void)syscall3(64, 1, (long)s, (long)n); // write
}
static inline void finish(long code) {
    (void)syscall1(93, code); // exit
    __builtin_unreachable();
}
static unsigned long length(const char *s) {
    unsigned long n = 0;
    while (s[n]) ++n;
    return n;
}
static int same(const char *a, const char *b, unsigned long n) {
    for (unsigned long i = 0; i < n; ++i) if (a[i] != b[i]) return 0;
    return 1;
}

__attribute__((noreturn)) void _start(void) {
    const unsigned long payload_len = length(payload);
    // openat(AT_FDCWD, path, O_RDWR|O_CREAT|O_TRUNC, 0600)
    long fd = syscall4(56, -100, (long)path, 0x242, 0600);
    if (fd < 0) { emit(fail_open, length(fail_open)); finish(1); }
    long written = syscall3(64, fd, (long)payload, payload_len);
    if (written != (long)payload_len) {
        (void)syscall1(57, fd); (void)syscall2(35, -100, (long)path);
        emit(fail_write, length(fail_write)); finish(2);
    }
    if (syscall3(62, fd, 0, 0) < 0) {
        (void)syscall1(57, fd); (void)syscall2(35, -100, (long)path);
        emit(fail_seek, length(fail_seek)); finish(3);
    }
    char buffer[sizeof(payload)];
    long read_count = syscall3(63, fd, (long)buffer, payload_len);
    (void)syscall1(57, fd);
    if (read_count != (long)payload_len) {
        (void)syscall2(35, -100, (long)path);
        emit(fail_read, length(fail_read)); finish(4);
    }
    if (!same(buffer, payload, payload_len)) {
        (void)syscall2(35, -100, (long)path);
        emit(fail_compare, length(fail_compare)); finish(5);
    }
    if (syscall2(35, -100, (long)path) < 0) {
        emit(fail_unlink, length(fail_unlink)); finish(6);
    }
    emit(success, length(success));
    finish(0);
}
