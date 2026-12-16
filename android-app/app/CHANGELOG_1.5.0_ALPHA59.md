# Alpha 1.5.0-alpha.59

## Experimental ARM CPU repacking
- Enable GGML_CPU_REPACK while retaining runtime feature and tensor-shape selection.
- Preserve the original GGUF file and quantization; weights may be repacked into an additional runtime layout in memory, without rewriting the model file.
- Enable the generic ARM64 CPU repack path. The Q4_K I8MM-specific kernel is not claimed active in this build and requires a separate runtime-safe backend-variant implementation.
- Report CPU_REPACK as active only when the model loader reports a non-zero repacked-weight buffer; a compiled backend or zero-sized buffer is not treated as proof of use.
- Repacking may increase model-load time and peak RAM; both are explicit acceptance metrics, not assumed free gains.
- Keep KleidiAI enabled and preserve all existing inference settings, thread counts, batch/micro-batch sizes, KV cache, sampling, and thermal thresholds.
- Compare CPU_REPACK enabled versus disabled before making any performance claim. The I8MM-specific repack path requires separate runtime-safe backend-variant work.
- Treat this as experimental until on-device TTFT/prefill, decode throughput, model-load time, peak RAM, and thermal status are compared against Alpha58.

## Version
- Android 1.5.0-alpha.59, versionCode 75.
