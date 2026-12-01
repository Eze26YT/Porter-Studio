#include <stdio.h>
#include <stdlib.h>
#include <sys/utsname.h>

int main(void) {
    struct utsname info;
    if (uname(&info) != 0) {
        perror("uname");
        return 2;
    }

    printf("PORTER_NATIVE_PROBE_OK\\n");
    printf("system=%s\\n", info.sysname);
    printf("release=%s\\n", info.release);
    printf("machine=%s\\n", info.machine);
    return 0;
}
