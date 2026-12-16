# Alpha 1.5.0-alpha.61

## Runtime-dispatched ARM I8MM backend experiment

- Enable llama.cpp dynamic CPU backends and runtime feature selection.
- Keep the baseline ARMv8 `libggml-cpu-android_armv8.0_1.so` backend as the universal fallback.
- Patch the pinned llama.cpp v1.1.1 Android variant list to add only one optimized `armv8.6-a + dotprod + fp16 + i8mm` backend. The upstream variants for SVE/SME and duplicate feature combinations are not packaged.
- The backend loader scores available CPU variants at runtime and loads the best supported backend from Android's private native-library directory.
- Pass `ApplicationInfo.nativeLibraryDir` through the JNI boundary and verify that a CPU backend was registered before loading a model.
- Capture the selected CPU backend path in diagnostics, alongside CPU_REPACK buffer information.
- No model quantization, sampling, KV-cache policy, batch sizes, thread counts, thermal thresholds, or Orchestrator scheduling are changed.

## Compatibility and size gate

- Devices without I8MM must fall back to the generic CPU backend.
- Verify that Gradle packages both the baseline ARMv8 backend and the I8MM backend shared library.
- Measure APK size increase and inspect all native dependencies before accepting the change.
- Verify runtime backend selection on an I8MM device and fallback behavior on a non-I8MM device before considering release.
- This is an experimental backend architecture change, not yet validated on physical devices.

## Version
- Android 1.5.0-alpha.61, versionCode 77.
- Based on Alpha60.
- Draft only; no merge to main.
