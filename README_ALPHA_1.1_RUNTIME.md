# HYBRID AI Story Engine · 1.1.0-alpha.1 Runtime integration

This iteration removes the diagnostic-only native build path. Android CMake now
requires a real llama.cpp checkout and fails immediately if it is absent.

## Pinned runtime

- Upstream: `ggml-org/llama.cpp`
- Release: `v1.1.1`
- Full commit: `1579b02545274244eb159d204218d8dfab37baf0`
- Target ABI: `arm64-v8a`
- Android platform: API 28+
- NDK: `27.2.12479018`
- CMake: `3.22.1`
- Gradle: `8.9`
- JDK: `17`

The commit is pinned because the JNI adapter uses llama.cpp's C API and must
not silently track a moving `master` branch. Its `include/llama.h` was checked
for the adapter's model/context creation, context limits, memory clearing,
tokenization, sampler, batch and decode APIs. The adapter still uses the legacy
`llama_batch_init` / `llama_batch_free` entry points, which are marked deprecated
in this revision but remain declared. The first Android CI compile will be the
compatibility gate; migrating to `llama_batch_ext` is a follow-up improvement.

## Build on Windows

1. Install Android Studio and its Android SDK Platform 35, NDK `27.2.12479018`
   and CMake `3.22.1` from SDK Manager.
2. Install Git.
3. From the project root, run:

   ```powershell
   .\tools\bootstrap_llama_cpp.ps1
   ```

4. Open `android-app/` in Android Studio and allow Gradle sync.
5. Build `app` > `Tasks` > `build` > `assembleDebug`, or run:

   ```powershell
   cd android-app
   gradle :app:assembleDebug
   ```

6. The installable debug APK is written to
   `android-app/app/build/outputs/apk/debug/app-debug.apk`.

## Build on Linux/macOS

Run `./tools/bootstrap_llama_cpp.sh`, then from `android-app/` run
`gradle :app:assembleDebug`.

## Automated APK

The GitHub Actions workflow `.github/workflows/android-apk.yml` performs the
same pinned-source checkout and Android build. After a successful run, download
the artifact named `HYBRID-AI-Story-Engine-debug-arm64` from the workflow run.
The debug APK is signed with Android's standard debug key and is suitable for
sideloading/testing. A personal release signing key is not included.

## Privacy boundaries

- The Android manifest continues to omit `android.permission.INTERNET`.
- GGUF files are imported into app-private storage and are not fetched by the
  runtime.
- The Gradle build requires network access to fetch source and dependencies;
  that is a build-time requirement, not an app runtime permission.
- This is not yet a binary-level network audit. Review merged manifests and
  dependencies in the final APK before making a formal zero-network claim.

## Validation status

The environment used to prepare this source package has no Android SDK, Android
NDK or Gradle installation and cannot resolve GitHub from the shell. Therefore
this package does not claim that the Android native library or APK has already
compiled. The automated workflow and local bootstrap scripts are included to
perform that real build in an Android-capable environment. On-device GGUF
loading, generation, memory pressure and thermal behavior remain acceptance
checks on the target phone.
