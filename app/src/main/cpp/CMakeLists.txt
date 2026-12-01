cmake_minimum_required(VERSION 3.22.1)
project(porter_native_probe C)

# Build the JNI library and a tiny standalone ELF. The ELF is packaged as an
# asset and copied to app-private storage solely for the execve capability test.
add_library(porter_native_probe SHARED native_probe.c)
target_compile_options(porter_native_probe PRIVATE -Wall -Wextra -Werror)


# A tiny standalone Android/ARM64 ELF used only to test execve from app-private storage.
add_executable(porter_exec_probe exec_probe.c)
set_target_properties(porter_exec_probe PROPERTIES
    RUNTIME_OUTPUT_DIRECTORY "${CMAKE_CURRENT_BINARY_DIR}/bin"
)
target_compile_options(porter_exec_probe PRIVATE -Wall -Wextra -Werror)

if(DEFINED PORTER_PROBE_ASSET_DIR AND NOT PORTER_PROBE_ASSET_DIR STREQUAL "")
    add_custom_command(TARGET porter_exec_probe POST_BUILD
        COMMAND "${CMAKE_COMMAND}" -E make_directory "${PORTER_PROBE_ASSET_DIR}"
        COMMAND "${CMAKE_COMMAND}" -E copy "$<TARGET_FILE:porter_exec_probe>" "${PORTER_PROBE_ASSET_DIR}/porter_exec_probe"
        COMMENT "Packaging standalone ARM64 probe as an Android asset"
        VERBATIM
    )
else()
    message(FATAL_ERROR "PORTER_PROBE_ASSET_DIR was not provided by Gradle")
endif()
