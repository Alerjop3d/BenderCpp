cmake_minimum_required(VERSION 3.22.1)
project(NanoBenderCpp)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_C_STANDARD 11)

# ── Optimización ARM ─────────────────────────────────
add_compile_options(
    -march=armv8.2-a+dotprod+i8mm
    -mtune=cortex-x4
    -O3
    -ffast-math
    -fno-finite-math-only
    -funroll-loops
    -fvisibility=hidden
)

# ── Opciones llama.cpp ───────────────────────────────
set(LLAMA_NATIVE OFF)
set(LLAMA_BUILD_TESTS OFF)
set(LLAMA_BUILD_EXAMPLES OFF)

set(GGML_NEON ON)
set(GGML_SVE OFF)
set(GGML_OPENMP OFF)

add_subdirectory(llama_cpp)

# ── Librería JNI ─────────────────────────────────────
add_library(NanoBenderCpp SHARED llama_bridge.cpp)

target_link_libraries(NanoBenderCpp
    llama
    ggml
    android
    log
)