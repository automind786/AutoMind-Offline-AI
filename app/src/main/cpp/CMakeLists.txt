cmake_minimum_required(VERSION 3.22.1)
project("automind_llama")

# ---------------------------------------------------------------------------
# PERFORMANCE: Gradle "debug" builds default to CMAKE_BUILD_TYPE=Debug (-O0),
# which makes llama.cpp 10-50x slower and is why replies hung on "Thinking...".
# Always compile the native engine optimised, whatever the Gradle variant.
# ---------------------------------------------------------------------------
set(CMAKE_BUILD_TYPE "Release")
set(CMAKE_C_FLAGS_RELEASE "-O3 -DNDEBUG")
set(CMAKE_CXX_FLAGS_RELEASE "-O3 -DNDEBUG")

# NEON dot-product kernels make Q4/Q8 matrix maths ~2-3x faster on modern ARM.
# Pass -PcpuBaseline=true to Gradle for very old phones without dotprod.
if(NOT DEFINED AUTOMIND_ARM_ARCH)
    set(AUTOMIND_ARM_ARCH "armv8.2-a+dotprod")
endif()
if(ANDROID_ABI STREQUAL "arm64-v8a")
    set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} -march=${AUTOMIND_ARM_ARCH}")
    set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -march=${AUTOMIND_ARM_ARCH}")
    set(GGML_CPU_ARM_ARCH "${AUTOMIND_ARM_ARCH}" CACHE STRING "" FORCE)
endif()

set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} -w")
set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -w")

set(LLAMA_FATAL_WARNINGS OFF CACHE BOOL "" FORCE)
set(GGML_FATAL_WARNINGS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)

set(LLAMA_CPP_DIR ${CMAKE_CURRENT_SOURCE_DIR}/llama.cpp)
add_subdirectory("${LLAMA_CPP_DIR}" llama_build)

add_library(llama-jni SHARED llama-jni.cpp)

target_include_directories(llama-jni PRIVATE
    ${LLAMA_CPP_DIR}/include
    ${LLAMA_CPP_DIR}/ggml/include
)

target_link_libraries(llama-jni
    llama
    log
)
