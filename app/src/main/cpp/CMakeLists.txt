cmake_minimum_required(VERSION 3.22.1)
project(porter_native_probe C)

# JNI library used by the app's supported Android native loading path.
add_library(porter_native_probe SHARED native_probe.c)
target_compile_options(porter_native_probe PRIVATE -Wall -Wextra -Werror)

# Standalone Android/ARM64 PIE executable used only to test execve from
# Android's installed native-library directory (not app filesDir).
add_executable(porter_exec_probe exec_probe.c)
set_target_properties(porter_exec_probe PROPERTIES
    RUNTIME_OUTPUT_DIRECTORY "${CMAKE_CURRENT_BINARY_DIR}/bin"
)
target_compile_options(porter_exec_probe PRIVATE -Wall -Wextra -Werror)

if(DEFINED PORTER_PROBE_JNILIBS_DIR AND NOT PORTER_PROBE_JNILIBS_DIR STREQUAL "")
    set(PORTER_PROBE_ABI_DIR "${PORTER_PROBE_JNILIBS_DIR}/arm64-v8a")
    add_custom_command(TARGET porter_exec_probe POST_BUILD
        COMMAND "${CMAKE_COMMAND}" -E make_directory "${PORTER_PROBE_ABI_DIR}"
        COMMAND "${CMAKE_COMMAND}" -E copy "$<TARGET_FILE:porter_exec_probe>" "${PORTER_PROBE_ABI_DIR}/libporter_exec_probe.so"
        COMMENT "Packaging standalone ARM64 probe as a JNI native-library payload"
        VERBATIM
    )
else()
    message(FATAL_ERROR "PORTER_PROBE_JNILIBS_DIR was not provided by Gradle")
endif()


# Freestanding ARM64 ELF used as a guest executable inside PRoot. It has no
# PT_INTERP and makes only write/exit syscalls, isolating PRoot from Bionic.
add_executable(porter_proot_guest_probe proot_guest_probe.c)
set_target_properties(porter_proot_guest_probe PROPERTIES
    RUNTIME_OUTPUT_DIRECTORY "${CMAKE_CURRENT_BINARY_DIR}/bin"
)
target_compile_options(porter_proot_guest_probe PRIVATE -Wall -Wextra -Werror -fno-stack-protector)
target_link_options(porter_proot_guest_probe PRIVATE -nostdlib -static -Wl,-e,_start -Wl,--build-id=none)
add_custom_command(TARGET porter_proot_guest_probe POST_BUILD
    COMMAND "${CMAKE_COMMAND}" -E copy "$<TARGET_FILE:porter_proot_guest_probe>" "${PORTER_PROBE_ABI_DIR}/libporter_proot_guest_probe.so"
    COMMENT "Packaging freestanding ARM64 PRoot guest probe"
    VERBATIM
)

# Dynamically linked Android/Bionic ELF used to compare against the
# freestanding guest. This should contain PT_INTERP and require linker64/libc.
add_executable(porter_proot_dynamic_guest_probe proot_dynamic_guest_probe.c)
set_target_properties(porter_proot_dynamic_guest_probe PROPERTIES
    RUNTIME_OUTPUT_DIRECTORY "${CMAKE_CURRENT_BINARY_DIR}/bin"
)
target_compile_options(porter_proot_dynamic_guest_probe PRIVATE -Wall -Wextra -Werror -fPIE)
target_link_options(porter_proot_dynamic_guest_probe PRIVATE -pie)
target_link_libraries(porter_proot_dynamic_guest_probe PRIVATE m)
add_custom_command(TARGET porter_proot_dynamic_guest_probe POST_BUILD
    COMMAND "${CMAKE_COMMAND}" -E copy "$<TARGET_FILE:porter_proot_dynamic_guest_probe>" "${PORTER_PROBE_ABI_DIR}/libporter_proot_dynamic_guest_probe.so"
    COMMENT "Packaging dynamically linked ARM64 PRoot guest probe"
    VERBATIM
)

# Freestanding ARM64 guest to validate PRoot filesystem syscall translation.
add_executable(porter_proot_filesystem_probe proot_filesystem_probe.c)
set_target_properties(porter_proot_filesystem_probe PROPERTIES
    RUNTIME_OUTPUT_DIRECTORY "${CMAKE_CURRENT_BINARY_DIR}/bin"
)
target_compile_options(porter_proot_filesystem_probe PRIVATE -Wall -Wextra -Werror -fno-stack-protector)
target_link_options(porter_proot_filesystem_probe PRIVATE -nostdlib -static -Wl,-e,_start -Wl,--build-id=none)
add_custom_command(TARGET porter_proot_filesystem_probe POST_BUILD
    COMMAND "${CMAKE_COMMAND}" -E copy "$<TARGET_FILE:porter_proot_filesystem_probe>" "${PORTER_PROBE_ABI_DIR}/libporter_proot_filesystem_probe.so"
    COMMENT "Packaging freestanding ARM64 PRoot filesystem probe"
    VERBATIM
)

# Freestanding ARM64 guest to validate process creation and wait semantics under PRoot.
add_executable(porter_proot_process_probe proot_process_probe.c)
set_target_properties(porter_proot_process_probe PROPERTIES
    RUNTIME_OUTPUT_DIRECTORY "${CMAKE_CURRENT_BINARY_DIR}/bin"
)
target_compile_options(porter_proot_process_probe PRIVATE -Wall -Wextra -Werror -fno-stack-protector)
target_link_options(porter_proot_process_probe PRIVATE -nostdlib -static -Wl,-e,_start -Wl,--build-id=none)
add_custom_command(TARGET porter_proot_process_probe POST_BUILD
    COMMAND "${CMAKE_COMMAND}" -E copy "$<TARGET_FILE:porter_proot_process_probe>" "${PORTER_PROBE_ABI_DIR}/libporter_proot_process_probe.so"
    COMMENT "Packaging freestanding ARM64 PRoot process probe"
    VERBATIM
)

# Freestanding ARM64 guest to validate SIGTERM delivery and signal wait status under PRoot.
add_executable(porter_proot_signal_probe proot_signal_probe.c)
set_target_properties(porter_proot_signal_probe PROPERTIES
    RUNTIME_OUTPUT_DIRECTORY "${CMAKE_CURRENT_BINARY_DIR}/bin"
)
target_compile_options(porter_proot_signal_probe PRIVATE -Wall -Wextra -Werror -fno-stack-protector)
target_link_options(porter_proot_signal_probe PRIVATE -nostdlib -static -Wl,-e,_start -Wl,--build-id=none)
add_custom_command(TARGET porter_proot_signal_probe POST_BUILD
    COMMAND "${CMAKE_COMMAND}" -E copy "$<TARGET_FILE:porter_proot_signal_probe>" "${PORTER_PROBE_ABI_DIR}/libporter_proot_signal_probe.so"
    COMMENT "Packaging freestanding ARM64 PRoot signal probe"
    VERBATIM
)

# Freestanding ARM64 guest to validate anonymous pipe IPC under PRoot.
add_executable(porter_proot_pipe_probe proot_pipe_probe.c)
set_target_properties(porter_proot_pipe_probe PROPERTIES
    RUNTIME_OUTPUT_DIRECTORY "${CMAKE_CURRENT_BINARY_DIR}/bin"
)
target_compile_options(porter_proot_pipe_probe PRIVATE -Wall -Wextra -Werror -fno-stack-protector)
target_link_options(porter_proot_pipe_probe PRIVATE -nostdlib -static -Wl,-e,_start -Wl,--build-id=none)
add_custom_command(TARGET porter_proot_pipe_probe POST_BUILD
    COMMAND "${CMAKE_COMMAND}" -E copy "$<TARGET_FILE:porter_proot_pipe_probe>" "${PORTER_PROBE_ABI_DIR}/libporter_proot_pipe_probe.so"
    COMMENT "Packaging freestanding ARM64 PRoot pipe probe"
    VERBATIM
)

# Freestanding ARM64 guest to validate bidirectional AF_UNIX socketpair IPC under PRoot.
add_executable(porter_proot_socketpair_probe proot_socketpair_probe.c)
set_target_properties(porter_proot_socketpair_probe PROPERTIES
    RUNTIME_OUTPUT_DIRECTORY "${CMAKE_CURRENT_BINARY_DIR}/bin"
)
target_compile_options(porter_proot_socketpair_probe PRIVATE -Wall -Wextra -Werror -fno-stack-protector)
target_link_options(porter_proot_socketpair_probe PRIVATE -nostdlib -static -Wl,-e,_start -Wl,--build-id=none)
add_custom_command(TARGET porter_proot_socketpair_probe POST_BUILD
    COMMAND "${CMAKE_COMMAND}" -E copy "$<TARGET_FILE:porter_proot_socketpair_probe>" "${PORTER_PROBE_ABI_DIR}/libporter_proot_socketpair_probe.so"
    COMMENT "Packaging freestanding ARM64 PRoot socketpair probe"
    VERBATIM
)

 
# Freestanding ARM64 guest to validate poll readiness and timeout semantics under PRoot.
add_executable(porter_proot_poll_probe proot_poll_probe.c)
set_target_properties(porter_proot_poll_probe PROPERTIES
    RUNTIME_OUTPUT_DIRECTORY "${CMAKE_CURRENT_BINARY_DIR}/bin"
)
target_compile_options(porter_proot_poll_probe PRIVATE -Wall -Wextra -Werror -fno-stack-protector)
target_link_options(porter_proot_poll_probe PRIVATE -nostdlib -static -Wl,-e,_start -Wl,--build-id=none)
add_custom_command(TARGET porter_proot_poll_probe POST_BUILD
    COMMAND "${CMAKE_COMMAND}" -E copy "$<TARGET_FILE:porter_proot_poll_probe>" "${PORTER_PROBE_ABI_DIR}/libporter_proot_poll_probe.so"
    COMMENT "Packaging freestanding ARM64 PRoot poll probe"
    VERBATIM
)

# Freestanding ARM64 guest to validate epoll event multiplexing under PRoot.
add_executable(porter_proot_epoll_probe proot_epoll_probe.c)
set_target_properties(porter_proot_epoll_probe PROPERTIES
    RUNTIME_OUTPUT_DIRECTORY "${CMAKE_CURRENT_BINARY_DIR}/bin"
)
target_compile_options(porter_proot_epoll_probe PRIVATE -Wall -Wextra -Werror -fno-stack-protector)
target_link_options(porter_proot_epoll_probe PRIVATE -nostdlib -static -Wl,-e,_start -Wl,--build-id=none)
add_custom_command(TARGET porter_proot_epoll_probe POST_BUILD
    COMMAND "${CMAKE_COMMAND}" -E copy "$<TARGET_FILE:porter_proot_epoll_probe>" "${PORTER_PROBE_ABI_DIR}/libporter_proot_epoll_probe.so"
    COMMENT "Packaging freestanding ARM64 PRoot epoll probe"
    VERBATIM
)
