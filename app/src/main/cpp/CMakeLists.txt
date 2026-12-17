cmake_minimum_required(VERSION 3.22.1)

project(deepport_native LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(deepport_native SHARED native_png.cpp)

target_compile_options(deepport_native PRIVATE -O2 -fexceptions -Wall -Wextra)

find_library(z-lib z)
find_library(jnigraphics-lib jnigraphics)

target_link_libraries(
    deepport_native
    PRIVATE
    ${z-lib}
    ${jnigraphics-lib}
)
