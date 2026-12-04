/*
 * Regression fixture for imported-function PLT resolution in rz-ghidra.
 * Build as a dynamically linked AArch64 ELF so main calls puts through PLT.
 */
#include <stdio.h>

int main(int argc, char **argv) {
    const char *message = argc > 1 ? argv[1] : "Porter Studio PLT import test";
    return puts(message) < 0;
}
