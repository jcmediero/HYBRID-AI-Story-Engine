# HYBRID AI Story Engine 1.4.0-alpha.2

## Q4_K_M bundled offline models
- Embeds Qwen3-4B Q4_K_M as the Narrator and Qwen3-1.7B Q4_K_M as the Orchestrator.
- Approximate combined GGUF size: 3.78 GB, around 583 MB smaller than the previous Q5_K_M pair.
- Removes the manual GGUF document-picker requirement from the main setup flow.
- Copies bundled GGUF assets atomically into the app's private model directory on first launch.
- Keeps model files local and preserves the no-INTERNET-permission manifest.
- Keeps the two model roles independently selectable and loadable.

## Build and storage notes
- GGUF assets are stored uncompressed in the APK.
- The APK will still be very large (roughly 3.8 GB plus application code).
- On first launch, the app copies the embedded models into private storage. This temporarily and persistently requires additional storage beyond the APK itself; allow ample free space before installing.
- Models are fetched by GitHub Actions from the upstream ggml-org Hugging Face repositories. The app itself does not download anything.
- This is an experimental sideload build. Large-APK installability, installation storage requirements, and runtime memory use must be validated on the target Galaxy S24 Ultra.
- Q4_K_M is a practical size/quality compromise; it is not lossless compared with Q5_K_M.
