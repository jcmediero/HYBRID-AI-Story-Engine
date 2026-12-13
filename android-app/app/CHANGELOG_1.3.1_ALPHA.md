# HYBRID AI Story Engine 1.3.1-alpha.1

- Fix: replace the multi-MIME OpenDocument picker with the Android GetContent picker using `*/*` for broader compatibility with device document providers.
- GGUF files are copied immediately into the app's private model directory, so persistable URI permissions are not required.
- No network permission added; model files remain local.
