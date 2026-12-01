// Freestanding ARM64 guest: validates file I/O plus directory and metadata operations under PRoot.
static const char dir[] = "/porter-proot-dir-probe";
static const char old_path[] = "/porter-proot-dir-probe/before.txt";
static const char new_path[] = "/porter-proot-dir-probe/after.txt";
static const char payload[] = "Porter Studio filesystem syscall probe";
static const char success[] =
    "PORTER_PROOT_FILESYSTEM_IO_OK\n"
    "create=ok\nwrite=ok\nreadback=ok\nunlink=ok\n"
    "PORTER_PROOT_FILESYSTEM_DIRS_OK\n"
    "mkdir=ok\ncreate_in_dir=ok\nchmod=ok\nrename=ok\nunlink=ok\nrmdir=ok\n"
    "PORTER_PROOT_FILESYSTEM_LIST_OK\n"
    "getdents64=ok\nentry_detected=ok\n"
    "PORTER_PROOT_FILESYSTEM_ADVANCED_OK\n"
    "nested_dirs=ok\nrelative_paths=ok\nsymbolic_links=ok\n"
    "missing_path_errno=ok\n"
    "PORTER_PROOT_FILESYSTEM_METADATA_OK\n"
    "stat=ok\nsymlink_lstat=ok\nfaccessat_read_write=ok\n"
    "PORTER_PROOT_FILESYSTEM_RELATIVE_MUTATION_OK\n"
    "renameat_relative=ok\nunlinkat_relative=ok\n";
static const char fail_dir[] = "PORTER_PROOT_FILESYSTEM_DIR_FAIL\nmkdirat failed\n";
static const char fail_open[] = "PORTER_PROOT_FILESYSTEM_DIR_FAIL\nopenat failed\n";
static const char fail_write[] = "PORTER_PROOT_FILESYSTEM_DIR_FAIL\nwrite failed\n";
static const char fail_chmod[] = "PORTER_PROOT_FILESYSTEM_DIR_FAIL\nfchmod failed\n";
static const char fail_rename[] = "PORTER_PROOT_FILESYSTEM_DIR_FAIL\nrenameat failed\n";
static const char fail_unlink[] = "PORTER_PROOT_FILESYSTEM_DIR_FAIL\nunlinkat failed\n";
static const char fail_rmdir[] = "PORTER_PROOT_FILESYSTEM_DIR_FAIL\nrmdir failed\n";
static inline void emit(const char *s, unsigned long n);
void *memcpy(void *destination, const void *source, unsigned long count) {
    volatile unsigned char *out = (volatile unsigned char *)destination;
    const volatile unsigned char *in = (const volatile unsigned char *)source;
    while (count-- > 0) *out++ = *in++;
    return destination;
}
static void emit_raw_result(const char *prefix, long value) {
    char out[160];
    const char zero[] = " (zero bytes)\n";
    const char end[] = "\n";
    unsigned long n = 0, start, digits = 0, v;
    while (prefix[n] && n < sizeof(out) - 32) { out[n] = prefix[n]; ++n; }
    if (value < 0) { out[n++] = '-'; v = (unsigned long)(-value); }
    else v = (unsigned long)value;
    start = n;
    do { out[n++] = (char)('0' + (v % 10)); v /= 10; ++digits; } while (v && n < sizeof(out) - 16);
    for (unsigned long i = 0; i < digits / 2; ++i) {
        char t = out[start + i];
        out[start + i] = out[start + digits - 1 - i];
        out[start + digits - 1 - i] = t;
    }
    const char *tail = value == 0 ? zero : end;
    for (unsigned long i = 0; tail[i]; ++i) out[n++] = tail[i];
    emit(out, n);
}
static const char fail_entry[] = "PORTER_PROOT_FILESYSTEM_ENTRY_FAIL\ngetdents64 returned data but before.txt was not detected\n";
static const char fail_nested[] = "PORTER_PROOT_FILESYSTEM_NESTED_FAIL\nnested directory creation failed\n";
static const char fail_relative[] = "PORTER_PROOT_FILESYSTEM_RELATIVE_FAIL\nrelative path operation failed\n";
static const char fail_symlink[] = "PORTER_PROOT_FILESYSTEM_SYMLINK_FAIL\nsymbolic link operation failed\n";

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
    (void)syscall3(64, 1, (long)s, (long)n);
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
    // mkdirat(AT_FDCWD, dir, 0700)
    if (syscall3(34, -100, (long)dir, 0700) < 0) {
        emit(fail_dir, length(fail_dir)); finish(1);
    }
    // Create a file inside the directory.
    long fd = syscall4(56, -100, (long)old_path, 0x242, 0600);
    if (fd < 0) {
        (void)syscall3(35, -100, (long)dir, 0x200);
        emit(fail_open, length(fail_open)); finish(2);
    }
    const unsigned long payload_len = length(payload);
    if (syscall3(64, fd, (long)payload, payload_len) != (long)payload_len) {
        (void)syscall1(57, fd);
        (void)syscall3(35, -100, (long)old_path, 0);
        (void)syscall3(35, -100, (long)dir, 0x200);
        emit(fail_write, length(fail_write)); finish(3);
    }
    // fchmod(fd, 0640)
    if (syscall3(52, fd, 0640, 0) < 0) {
        (void)syscall1(57, fd);
        (void)syscall3(35, -100, (long)old_path, 0);
        (void)syscall3(35, -100, (long)dir, 0x200);
        emit(fail_chmod, length(fail_chmod)); finish(4);
    }
    (void)syscall1(57, fd);
    // List directory contents using getdents64 and confirm the expected entry.
    long dirfd = syscall4(56, -100, (long)dir, 0, 0);
    if (dirfd < 0) {
        (void)syscall1(57, fd);
        (void)syscall3(35, -100, (long)old_path, 0);
        (void)syscall3(35, -100, (long)dir, 0x200);
        emit_raw_result("PORTER_PROOT_FILESYSTEM_OPENAT_FAIL\nopenat raw return=", dirfd); finish(8);
    }
    char entries[512];
    int found = 0;
    long bytes = syscall3(61, dirfd, (long)entries, sizeof(entries));
    if (bytes <= 0) {
        (void)syscall1(57, dirfd);
        (void)syscall3(35, -100, (long)old_path, 0);
        (void)syscall3(35, -100, (long)dir, 0x200);
        emit_raw_result("PORTER_PROOT_FILESYSTEM_GETDENTS_FAIL\ngetdents64 raw return=", bytes);
        finish(8);
    }
    long pos = 0;
    while (pos < bytes) {
        // linux_dirent64: d_reclen at byte 16; name starts at byte 19.
        unsigned short reclen = (unsigned short)((unsigned char)entries[pos + 16] |
            ((unsigned short)(unsigned char)entries[pos + 17] << 8));
        if (reclen < 20 || pos + reclen > bytes) break;
        const char *name = entries + pos + 19;
        if (name[0] == 'b' && name[1] == 'e' && name[2] == 'f' &&
            name[3] == 'o' && name[4] == 'r' && name[5] == 'e' &&
            name[6] == '.' && name[7] == 't' && name[8] == 'x' &&
            name[9] == 't' && name[10] == 0) found = 1;
        pos += reclen;
    }
    (void)syscall1(57, dirfd);
    if (!found) {
        (void)syscall3(35, -100, (long)old_path, 0);
        (void)syscall3(35, -100, (long)dir, 0x200);
        emit(fail_entry, length(fail_entry)); finish(9);
    }
    // Advanced checks: nested directories and paths relative to dirfd.
    dirfd = syscall4(56, -100, (long)dir, 0, 0);
    if (dirfd < 0 || syscall3(34, dirfd, (long)"nested", 0700) < 0) {
        if (dirfd >= 0) (void)syscall1(57, dirfd);
        (void)syscall3(35, -100, (long)old_path, 0);
        (void)syscall3(35, -100, (long)dir, 0x200);
        emit(fail_nested, length(fail_nested)); finish(10);
    }
    long nestedfd = syscall4(56, dirfd, (long)"nested/relative.txt", 0x241, 0600);
    const char relative_payload[] = "relative-path-ok";
    const unsigned long relative_len = length(relative_payload);
    if (nestedfd < 0 || syscall3(64, nestedfd, (long)relative_payload, relative_len) != (long)relative_len) {
        if (nestedfd >= 0) (void)syscall1(57, nestedfd);
        (void)syscall3(35, dirfd, (long)"nested", 0x200);
        (void)syscall1(57, dirfd);
        emit(fail_relative, length(fail_relative)); finish(11);
    }
    (void)syscall1(57, nestedfd);
    nestedfd = syscall4(56, dirfd, (long)"nested/relative.txt", 0, 0);
    char relative_readback[32];
    long relative_bytes = nestedfd < 0 ? nestedfd : syscall3(63, nestedfd, (long)relative_readback, sizeof(relative_readback));
    if (nestedfd >= 0) (void)syscall1(57, nestedfd);
    int relative_ok = relative_bytes == (long)relative_len;
    for (unsigned long i = 0; relative_ok && i < relative_len; ++i)
        if (relative_readback[i] != relative_payload[i]) relative_ok = 0;
    if (!relative_ok) {
        (void)syscall3(35, dirfd, (long)"nested/relative.txt", 0);
        (void)syscall3(35, dirfd, (long)"nested", 0x200);
        (void)syscall1(57, dirfd);
        emit(fail_relative, length(fail_relative)); finish(11);
    }
    // symlinkat(target, dirfd, linkpath), then readlinkat verifies its target.
    if (syscall3(36, (long)"nested/relative.txt", dirfd, (long)"nested-link") < 0) {
        (void)syscall3(35, dirfd, (long)"nested/relative.txt", 0);
        (void)syscall3(35, dirfd, (long)"nested", 0x200);
        (void)syscall1(57, dirfd);
        emit(fail_symlink, length(fail_symlink)); finish(12);
    }
    // Metadata checks: stat follows the symlink; AT_SYMLINK_NOFOLLOW reports the link itself.
    unsigned char target_stat[144];
    unsigned char link_stat[144];
    long target_stat_result = syscall4(79, dirfd, (long)"nested-link", (long)target_stat, 0);
    long link_stat_result = syscall4(79, dirfd, (long)"nested-link", (long)link_stat, 0x100);
    unsigned int target_mode = (unsigned int)target_stat[16] |
        ((unsigned int)target_stat[17] << 8) |
        ((unsigned int)target_stat[18] << 16) |
        ((unsigned int)target_stat[19] << 24);
    unsigned int link_mode = (unsigned int)link_stat[16] |
        ((unsigned int)link_stat[17] << 8) |
        ((unsigned int)link_stat[18] << 16) |
        ((unsigned int)link_stat[19] << 24);
    if (target_stat_result < 0 || link_stat_result < 0 ||
        (target_mode & 0170000) != 0100000 || (link_mode & 0170000) != 0120000) {
        (void)syscall3(35, dirfd, (long)"nested-link", 0);
        (void)syscall3(35, dirfd, (long)"nested/relative.txt", 0);
        (void)syscall3(35, dirfd, (long)"nested", 0x200);
        (void)syscall1(57, dirfd);
        emit("PORTER_PROOT_FILESYSTEM_STAT_FAIL\nstat/lstat type detection failed\n", length("PORTER_PROOT_FILESYSTEM_STAT_FAIL\nstat/lstat type detection failed\n")); finish(14);
    }
    // faccessat verifies that the created target is readable and writable.
    if (syscall4(48, dirfd, (long)"nested/relative.txt", 6, 0) < 0) {
        (void)syscall3(35, dirfd, (long)"nested-link", 0);
        (void)syscall3(35, dirfd, (long)"nested/relative.txt", 0);
        (void)syscall3(35, dirfd, (long)"nested", 0x200);
        (void)syscall1(57, dirfd);
        emit("PORTER_PROOT_FILESYSTEM_ACCESS_FAIL\nfaccessat R_OK|W_OK failed\n", length("PORTER_PROOT_FILESYSTEM_ACCESS_FAIL\nfaccessat R_OK|W_OK failed\n")); finish(15);
    }
    char link_target[64];
    long link_bytes = syscall4(78, dirfd, (long)"nested-link", (long)link_target, sizeof(link_target));
    const char expected_target[] = "nested/relative.txt";
    int link_ok = link_bytes == (long)length(expected_target);
    for (unsigned long i = 0; link_ok && i < length(expected_target); ++i)
        if (link_target[i] != expected_target[i]) link_ok = 0;
    if (!link_ok || syscall3(35, dirfd, (long)"nested-link", 0) < 0) {
        (void)syscall3(35, dirfd, (long)"nested/relative.txt", 0);
        (void)syscall3(35, dirfd, (long)"nested", 0x200);
        (void)syscall1(57, dirfd);
        emit(fail_symlink, length(fail_symlink)); finish(12);
    }
    // A missing relative path must fail with -ENOENT (-2).
    long missingfd = syscall4(56, dirfd, (long)"does-not-exist", 0, 0);
    if (missingfd != -2) {
        if (missingfd >= 0) (void)syscall1(57, missingfd);
        (void)syscall3(35, dirfd, (long)"nested/relative.txt", 0);
        (void)syscall3(35, dirfd, (long)"nested", 0x200);
        (void)syscall1(57, dirfd);
        emit_raw_result("PORTER_PROOT_FILESYSTEM_ERRNO_FAIL\nmissing path raw return=", missingfd); finish(13);
    }
    // Rename a nested file using dirfd-relative paths, reopen it, then unlink it.
    if (syscall5(38, dirfd, (long)"nested/relative.txt", dirfd, (long)"nested/renamed.txt", 0) < 0) {
        (void)syscall3(35, dirfd, (long)"nested/relative.txt", 0);
        (void)syscall3(35, dirfd, (long)"nested", 0x200);
        (void)syscall1(57, dirfd);
        emit("PORTER_PROOT_FILESYSTEM_RELATIVE_RENAME_FAIL\\nrenameat relative path failed\\n", length("PORTER_PROOT_FILESYSTEM_RELATIVE_RENAME_FAIL\\nrenameat relative path failed\\n")); finish(16);
    }
    long renamedfd = syscall4(56, dirfd, (long)"nested/renamed.txt", 0, 0);
    if (renamedfd < 0 || syscall1(57, renamedfd) < 0 || syscall3(35, dirfd, (long)"nested/renamed.txt", 0) < 0) {
        if (renamedfd >= 0) (void)syscall1(57, renamedfd);
        (void)syscall3(35, dirfd, (long)"nested/renamed.txt", 0);
        (void)syscall3(35, dirfd, (long)"nested", 0x200);
        (void)syscall1(57, dirfd);
        emit("PORTER_PROOT_FILESYSTEM_RELATIVE_UNLINK_FAIL\\nunlinkat relative path failed\\n", length("PORTER_PROOT_FILESYSTEM_RELATIVE_UNLINK_FAIL\\nunlinkat relative path failed\\n")); finish(17);
    }
    if (syscall3(35, dirfd, (long)"nested", 0x200) < 0) {
        (void)syscall1(57, dirfd);
        emit(fail_nested, length(fail_nested)); finish(10);
    }
    (void)syscall1(57, dirfd);
    // renameat(AT_FDCWD, old_path, AT_FDCWD, new_path)
    if (syscall5(38, -100, (long)old_path, -100, (long)new_path, 0) < 0) {
        (void)syscall3(35, -100, (long)old_path, 0);
        (void)syscall3(35, -100, (long)dir, 0x200);
        emit(fail_rename, length(fail_rename)); finish(5);
    }
    if (syscall3(35, -100, (long)new_path, 0) < 0) {
        emit(fail_unlink, length(fail_unlink)); finish(6);
    }
    // unlinkat(..., AT_REMOVEDIR)
    if (syscall3(35, -100, (long)dir, 0x200) < 0) {
        emit(fail_rmdir, length(fail_rmdir)); finish(7);
    }
    emit(success, length(success));
    finish(0);
}
