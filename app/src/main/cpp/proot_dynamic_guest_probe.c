#include <unistd.h>
#include <math.h>

int main(void) {
    /* Force a real call through the dynamically linked libm dependency. */
    const double result = sqrt(81.0);
    if (result != 9.0) {
        static const char failure[] = "PORTER_PROOT_DYNAMIC_LIBM_FAIL\n";
        (void) write(STDOUT_FILENO, failure, sizeof(failure) - 1);
        return 2;
    }
    static const char message[] =
        "PORTER_PROOT_DYNAMIC_ELF_OK\n"
        "PORTER_PROOT_DYNAMIC_LIBM_CALL_OK\n"
        "sqrt(81)=9\n";
    ssize_t written = write(STDOUT_FILENO, message, sizeof(message) - 1);
    return written == (ssize_t)(sizeof(message) - 1) ? 0 : 1;
}
