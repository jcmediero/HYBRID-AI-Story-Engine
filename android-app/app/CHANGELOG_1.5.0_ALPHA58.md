# Alpha 1.5.0-alpha.58

## ARM kernel compatibility diagnostics
- Expose a concise backend compatibility summary alongside loaded model information.
- Report when Q4_K has no compatible KleidiAI kernel and therefore uses GGML's alternative CPU path.
- Report when an I8MM Q4_0 kernel is available, and whether SME is enabled.
- Keep the full backend log and existing generation metrics unchanged.
- Diagnostic only: no change to model quantization, inference scheduling, thread counts, batch/micro-batch sizes, KV cache, or thermal policy.

## Version
- Android 1.5.0-alpha.58, versionCode 74.
