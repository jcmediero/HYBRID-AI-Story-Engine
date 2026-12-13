# HYBRID AI Story Engine 1.4.0-alpha.1

## Bundled offline models
- Embeds the Qwen3-4B Q5_K_M narrator and Qwen3-1.7B Q5_K_M orchestrator in the APK build.
- Removes the manual GGUF document-picker requirement from the main setup flow.
- Copies bundled GGUF assets atomically into the app's private model directory on first launch.
- Keeps model files local and preserves the no-INTERNET-permission manifest.
- Leaves the two model roles independently selectable and loadable.

## Build notes
- GGUF assets are stored uncompressed in the APK so they can be streamed efficiently.
- The APK is expected to be several gigabytes. Installation requires substantial free storage because the app copies the embedded model files into its private directory.
- Models are downloaded by the GitHub Actions build from their upstream Hugging Face repositories; they are not downloaded by the app.
- This is an experimental packaging build. Large-APK installability and runtime memory use must be validated on the target Galaxy S24 Ultra before treating the bundled configuration as stable.
