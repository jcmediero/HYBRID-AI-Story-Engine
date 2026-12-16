$ErrorActionPreference = 'Stop'
$Root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$Destination = Join-Path $Root 'android-app/app/src/main/cpp/llama.cpp'
$Repository = 'https://github.com/ggml-org/llama.cpp.git'
$Tag = 'v1.1.1'
$Commit = '1579b02545274244eb159d204218d8dfab37baf0'

if (-not (Get-Command git -ErrorAction SilentlyContinue)) {
    throw 'Git is required.'
}

$Parent = Split-Path $Destination
New-Item -ItemType Directory -Force -Path $Parent | Out-Null
if (Test-Path $Destination) {
    Remove-Item -LiteralPath $Destination -Recurse -Force
}

# Clone the immutable release tag, then verify its exact commit. Fetching an
# unadvertised raw SHA can be rejected by some Git transports.
git clone --depth 1 --branch $Tag $Repository $Destination
if ($LASTEXITCODE -ne 0) {
    throw 'Unable to clone the pinned llama.cpp release.'
}

$Actual = (git -C $Destination rev-parse HEAD).Trim()
if ($LASTEXITCODE -ne 0 -or $Actual -ne $Commit) {
    throw "llama.cpp revision mismatch: expected $Commit, got $Actual"
}
if (-not (Test-Path (Join-Path $Destination 'CMakeLists.txt')) -or
    -not (Test-Path (Join-Path $Destination 'include/llama.h'))) {
    throw 'llama.cpp checkout is incomplete.'
}
$Patch = Join-Path $Root 'tools/patches/llama-cpp-android-i8mm-only.patch'
git -C $Destination apply $Patch
if ($LASTEXITCODE -ne 0) {
    throw 'Unable to apply the minimal Android I8MM backend patch.'
}
git -C $Destination diff --check
if ($LASTEXITCODE -ne 0) {
    throw 'The Android I8MM backend patch has whitespace errors.'
}
$CpuCmake = Get-Content (Join-Path $Destination 'ggml/src/CMakeLists.txt') -Raw
if ($CpuCmake -notmatch 'ggml_add_cpu_backend_variant\(android_armv8\.6_1') {
    throw 'The Android I8MM backend patch was not applied.'
}
Write-Host "llama.cpp $Tag ready at $Actual"
Write-Host 'Next: open android-app in Android Studio and build :app:assembleDebug.'
