#!/usr/bin/env python3
"""Apply a narrow, idempotent Android CPU-variant patch to pinned llama.cpp."""
from pathlib import Path
import sys

if len(sys.argv) != 2:
    raise SystemExit("usage: patch_llama_android_i8mm.py <llama.cpp-directory>")

cmake_file = Path(sys.argv[1]) / "ggml" / "src" / "CMakeLists.txt"
if not cmake_file.is_file():
    raise SystemExit(f"llama.cpp CMake file not found: {cmake_file}")

source = cmake_file.read_text(encoding="utf-8")
original = """        elseif (CMAKE_SYSTEM_NAME MATCHES "Android")
            # Android-specific backends with SoC-compatible feature sets
            ggml_add_cpu_backend_variant(android_armv8.0_1)
            ggml_add_cpu_backend_variant(android_armv8.2_1    DOTPROD)
            ggml_add_cpu_backend_variant(android_armv8.2_2    DOTPROD FP16_VECTOR_ARITHMETIC)
            ggml_add_cpu_backend_variant(android_armv8.6_1    DOTPROD FP16_VECTOR_ARITHMETIC MATMUL_INT8)
            ggml_add_cpu_backend_variant(android_armv9.0_1    DOTPROD MATMUL_INT8 FP16_VECTOR_ARITHMETIC SVE2)
            ggml_add_cpu_backend_variant(android_armv9.2_1    DOTPROD MATMUL_INT8 FP16_VECTOR_ARITHMETIC SVE SME)
            ggml_add_cpu_backend_variant(android_armv9.2_2    DOTPROD MATMUL_INT8 FP16_VECTOR_ARITHMETIC SVE SVE2 SME)
"""
replacement = """        elseif (CMAKE_SYSTEM_NAME MATCHES "Android")
            # HYBRID AI: retain a baseline ARMv8 backend as the universal
            # fallback, and add only one runtime-dispatched I8MM variant.
            # This avoids shipping every upstream Android CPU variant.
            ggml_add_cpu_backend_variant(android_armv8.0_1)
            ggml_add_cpu_backend_variant(android_armv8.6_1    DOTPROD FP16_VECTOR_ARITHMETIC MATMUL_INT8)
"""

if source.count(replacement) == 1:
    print("Android I8MM backend patch already applied.")
elif source.count(original) == 1:
    cmake_file.write_bytes(source.replace(original, replacement, 1).encode("utf-8"))
    print("Applied minimal Android I8MM backend variant patch.")
else:
    raise SystemExit(
        "Unexpected llama.cpp Android CPU variant block. "
        "Refusing to modify a source layout that does not match the pinned revision."
    )
