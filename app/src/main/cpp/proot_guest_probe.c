// Freestanding AArch64 Linux ELF: no libc, dynamic linker, or PT_INTERP.
static const char message[] = "PORTER_PROOT_GUEST_ELF_OK\\n";

__attribute__((noreturn)) void _start(void) {
    register long x0 __asm__("x0") = 1;
    register const char *x1 __asm__("x1") = message;
    register long x2 __asm__("x2") = sizeof(message) - 1;
    register long x8 __asm__("x8") = 64; // AArch64 __NR_write
    __asm__ volatile("svc 0" : "+r"(x0) : "r"(x1), "r"(x2), "r"(x8) : "memory");

    x0 = 0;
    x8 = 93; // AArch64 __NR_exit
    __asm__ volatile("svc 0" : : "r"(x0), "r"(x8) : "memory");
    __builtin_unreachable();
}
