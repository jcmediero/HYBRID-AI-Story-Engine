cmake_minimum_required(VERSION 3.22.1)
project(hybrid_inference LANGUAGES C CXX)

# llama.cpp is fetched explicitly by tools/bootstrap_llama_cpp.* at a pinned
# commit. The build itself never downloads source or dependencies.
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
# Runtime-dispatched ARM kernels for mobile CPUs.
set(GGML_CPU_KLEIDIAI ON CACHE BOOL "" FORCE)
# Experimental: enable GGML's ARM repack backend. On DOTPROD/I8MM devices this
# can select optimized Q4_K/Q6_K matrix kernels without changing model quantization.
# Runtime shape/feature checks keep unsupported tensors on their normal CPU path.
set(GGML_CPU_REPACK ON CACHE BOOL "" FORCE)

# Compile only the isolated ARM repack-kernel translation unit with I8MM/DOTPROD
# enabled. The main CPU backend and feature probes remain baseline ARM64.
# llama.cpp selects these kernels at runtime only after CPU feature checks.
# Disable compiler auto-vectorization in this file so baseline helper paths do
# not accidentally acquire optional instructions from the wider -march target.
if(ANDROID AND CMAKE_ANDROID_ARCH_ABI STREQUAL "arm64-v8a")
    set_source_files_properties(
        "${CMAKE_CURRENT_SOURCE_DIR}/llama.cpp/ggml/src/ggml-cpu/arch/arm/repack.cpp"
        PROPERTIES COMPILE_OPTIONS "-march=armv8.6-a+dotprod+i8mm;-fno-vectorize;-fno-slp-vectorize"
    )
endif()
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)

if(NOT EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/llama.cpp/CMakeLists.txt")
    message(FATAL_ERROR
        "llama.cpp source is missing. Run tools/bootstrap_llama_cpp.sh (or .ps1) "
        "from the project root. HYBRID AI will not build a fake inference stub.")
endif()

# assembleDebug uses CMAKE_BUILD_TYPE=Debug. Keep symbols but optimize native
# inference: without -O2, prompt prefill on mobile CPUs can appear frozen.
add_compile_options($<$<CONFIG:Debug>:-O2>)

add_subdirectory(llama.cpp EXCLUDE_FROM_ALL)

add_library(hybrid_inference SHARED native-lib.cpp)
target_compile_features(hybrid_inference PRIVATE cxx_std_17)
target_compile_options(hybrid_inference PRIVATE -Wall -Wextra -O2)
target_compile_definitions(hybrid_inference PRIVATE HYBRID_WITH_LLAMA_CPP=1)
target_link_libraries(hybrid_inference PRIVATE llama)
