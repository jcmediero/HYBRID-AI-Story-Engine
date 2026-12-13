# 1.1.0-alpha.1 · Runtime integration path

- Pinned llama.cpp upstream to release v1.1.1 at full commit
  `1579b02545274244eb159d204218d8dfab37baf0`.
- Added Windows PowerShell and POSIX bootstrap scripts with commit verification.
- Android CMake now fails instead of producing a diagnostic no-inference stub
  when llama.cpp source is missing.
- Added GitHub Actions workflow to compile and publish an installable arm64
  debug APK artifact.
- Bumped Android versionCode to 11 and versionName to 1.1.0-alpha.1.
- Kept the no-INTERNET manifest policy.

Not yet verified in this environment: Android NDK compilation, Gradle APK build,
installation on a phone, real GGUF generation, or sustained dual-model operation.
