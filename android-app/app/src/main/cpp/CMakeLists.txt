cmake_minimum_required(VERSION 3.22.1)
project(hybrid_inference LANGUAGES C CXX)

# llama.cpp is fetched explicitly by tools/bootstrap_llama_cpp.* at a pinned
# commit. The build itself never downloads source or dependencies.
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
# Dynamic CPU backend selection: ship a generic fallback plus a runtime-checked I8MM variant.
set(BUILD_SHARED_LIBS ON CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL ON CACHE BOOL "" FORCE)
set(GGML_CPU_ALL_VARIANTS ON CACHE BOOL "" FORCE)
# Runtime-dispatched ARM kernels for mobile CPUs.
set(GGML_CPU_KLEIDIAI ON CACHE BOOL "" FORCE)
# Experimental: enable GGML's CPU repack backend without changing model quantization.
# The exact optimized kernel depends on the CPU backend compiled for this build.
set(GGML_CPU_REPACK ON CACHE BOOL "" FORCE)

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
