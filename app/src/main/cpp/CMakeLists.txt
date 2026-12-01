cmake_minimum_required(VERSION 3.22.1)
project(porter_native_probe C)

# Build the JNI library and a tiny standalone ELF. The ELF is packaged as an
# asset and copied to app-private storage solely for the execve capability test.
add_library(porter_native_probe SHARED native_probe.c)
target_compile_options(porter_native_probe PRIVATE -Wall -Wextra -Werror)


# A tiny standalone Android/ARM64 ELF used only to test execve from app-private storage.
add_executable(porter_exec_probe exec_probe.c)
set_target_properties(porter_exec_probe PROPERTIES
    RUNTIME_OUTPUT_DIRECTORY "${CMAKE_LIBRARY_OUTPUT_DIRECTORY}"
)
target_compile_options(porter_exec_probe PRIVATE -Wall -Wextra -Werror)
