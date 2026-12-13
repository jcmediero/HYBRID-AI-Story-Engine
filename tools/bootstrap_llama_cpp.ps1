$ErrorActionPreference = 'Stop'
$Root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$Destination = Join-Path $Root 'android-app/app/src/main/cpp/llama.cpp'
$Repository = 'https://github.com/ggml-org/llama.cpp.git'
$Commit = '1579b02545274244eb159d204218d8dfab37baf0'

if (-not (Get-Command git -ErrorAction SilentlyContinue)) {
    throw 'Git is required.'
}

if (Test-Path (Join-Path $Destination '.git')) {
    git -C $Destination fetch --depth 1 origin $Commit
    git -C $Destination checkout --detach $Commit
} else {
    if (Test-Path $Destination) {
        throw "$Destination exists but is not a Git checkout. Move it away first."
    }
    New-Item -ItemType Directory -Force -Path (Split-Path $Destination) | Out-Null
    git clone --filter=blob:none --no-checkout $Repository $Destination
    git -C $Destination fetch --depth 1 origin $Commit
    git -C $Destination checkout --detach $Commit
}

$Actual = (git -C $Destination rev-parse HEAD).Trim()
if ($Actual -ne $Commit) {
    throw "llama.cpp revision mismatch: $Actual"
}
if (-not (Test-Path (Join-Path $Destination 'include/llama.h'))) {
    throw 'llama.cpp checkout is incomplete.'
}
Write-Host "llama.cpp ready at $Actual"
Write-Host 'Next: open android-app in Android Studio and build :app:assembleDebug.'
