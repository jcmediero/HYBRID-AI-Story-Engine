# Persistent Android APK signing

The CI workflow can sign every debug APK with one persistent keystore. This is
required for Android to accept a new APK as an update to an already installed
copy signed with that same keystore.

## One-time repository setup

1. Create a dedicated Android upload keystore and keep a secure offline backup.
   Do not commit the keystore to the repository.
2. Base64-encode the keystore file (for example:
   `base64 -w 0 upload-keystore.jks` on Linux).
3. In GitHub, open **Settings → Secrets and variables → Actions → New repository secret**.
4. Add these four repository secrets:
   - `ANDROID_SIGNING_KEYSTORE_BASE64`: the complete base64-encoded keystore.
   - `ANDROID_SIGNING_STORE_PASSWORD`: keystore password.
   - `ANDROID_SIGNING_KEY_ALIAS`: key alias.
   - `ANDROID_SIGNING_KEY_PASSWORD`: key password.
5. Keep the keystore and passwords backed up. Losing them means future APKs
   cannot update installations signed with this key.

The workflow checks for all four secrets and uses the persistent key when
available. If any secret is missing, it emits a warning and builds with the
runner's temporary debug key. Such an APK is for clean-install testing only
and must not be presented as update-compatible.

## Important migration note

An APK previously signed with a different or temporary CI debug key cannot be
updated with this new signing identity. Android requires the signing
certificate to match. Unless the original private key is recovered, that
existing installation must be uninstalled once before installing the first
APK signed with the persistent keystore. Back up/export any app data first.
All subsequent APKs built with the configured secrets can be installed over
that persistent-signed version.
