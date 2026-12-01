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
