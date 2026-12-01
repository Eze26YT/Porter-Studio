cmake_minimum_required(VERSION 3.22.1)
project(porter_native_probe C)

add_executable(porter_native_probe native_probe.c)
target_compile_options(porter_native_probe PRIVATE -Wall -Wextra -Werror)
set_target_properties(porter_native_probe PROPERTIES
    OUTPUT_NAME "porter_native_probe"
    RUNTIME_OUTPUT_DIRECTORY "${CMAKE_CURRENT_SOURCE_DIR}/../assets"
)
file(MAKE_DIRECTORY "${CMAKE_CURRENT_SOURCE_DIR}/../assets")
