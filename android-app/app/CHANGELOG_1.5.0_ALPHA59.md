# Alpha 1.5.0-alpha.59

## Experimental ARM CPU repacking
- Enable GGML_CPU_REPACK while retaining runtime feature and tensor-shape selection.
- Preserve the existing GGUF model files and quantization; no model conversion is performed.
- On supported ARM devices, GGML can select repacked Q4_K/Q6_K paths, including I8MM variants where eligible, instead of always using the non-repacked CPU kernels.
- Add a concise diagnostic when the model loader reports a CPU_REPACK weight buffer.
- Keep KleidiAI enabled and preserve all existing inference settings, thread counts, batch/micro-batch sizes, KV cache, sampling, and thermal thresholds.
- Treat this as experimental until on-device TTFT/prefill, decode throughput, model-load time, peak RAM, and thermal status are compared against Alpha58.

## Version
- Android 1.5.0-alpha.59, versionCode 75.
