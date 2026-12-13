# Letty Brain on the phone: llama.cpp + a small JNI bridge (libletty.so).
# Built only when LETTY_BETA=true in secrets.properties (see app/build.gradle.kts).
#
# llama.cpp is pinned to the exact commit the Mac used to convert / benchmark the model
# (ConfessModel/llama.cpp), and downloaded at build time. Like llama.cpp's own Android example,
# the CPU backend is built in several variants (plain armv8, dotprod, i8mm, …) and the right one is
# loaded at runtime from the app's native library folder — so cheap and new phones both get the
# fastest code they support.
cmake_minimum_required(VERSION 3.22.1)
project(letty C CXX)

set(CMAKE_C_STANDARD 11)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(LLAMA_COMMIT c56be864f482dc88a6d62a0816a265034941935f)

include(FetchContent)
# (No DOWNLOAD_EXTRACT_TIMESTAMP: CMake 3.22 doesn't know it and would read it as a second URL.)
FetchContent_Declare(llama
        URL https://github.com/ggml-org/llama.cpp/archive/${LLAMA_COMMIT}.tar.gz)

# Only the library: no tools, tests, server, downloads or HTTPS.
set(BUILD_SHARED_LIBS      ON  CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS      OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS      OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES   OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER     OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON     OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP        OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_UI         OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL             OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL          OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE            OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL        ON  CACHE BOOL "" FORCE)
set(GGML_CPU_ALL_VARIANTS  ON  CACHE BOOL "" FORCE)
set(GGML_OPENMP            OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE         OFF CACHE BOOL "" FORCE)
if (ANDROID_ABI STREQUAL "arm64-v8a")
    set(GGML_SYSTEM_ARCH "ARM" CACHE STRING "" FORCE)
endif ()

FetchContent_MakeAvailable(llama)

add_library(letty SHARED letty_jni.cpp)
target_link_libraries(letty PRIVATE llama ggml)
if (ANDROID)
    target_link_libraries(letty PRIVATE android log)
endif ()
target_compile_options(letty PRIVATE -O2 -Wall)
