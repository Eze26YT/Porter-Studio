cmake_minimum_required(VERSION 3.22.1)
project(porter_native_probe C)

add_executable(porter_native_probe native_probe.c)
target_compile_options(porter_native_probe PRIVATE -Wall -Wextra -Werror)

# Keep generated native binaries out of the source tree.
set(PORTER_NATIVE_OUTPUT_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../build/generated/nativeProbeBin")
file(MAKE_DIRECTORY "${PORTER_NATIVE_OUTPUT_DIR}")

set_target_properties(porter_native_probe PROPERTIES
    OUTPUT_NAME "porter_native_probe"
    RUNTIME_OUTPUT_DIRECTORY "${PORTER_NATIVE_OUTPUT_DIR}"
)
