[CmdletBinding()]
param(
    [ValidateSet("release", "debug")]
    [string]$Profile = "release",

    [int]$MinApiLevel = 26,

    [switch]$SkipJniLibs,
    [switch]$SkipBindgen
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$jniOut = Join-Path $root 'android/glass-core-ffi/src/main/jniLibs'
$kotlinOut = Join-Path $root 'android/glass-core-ffi/src/main/kotlin'
$uniffiConfig = Join-Path $root 'crates/glass-ffi/uniffi.toml'
$targetDir = Join-Path $root 'target'

$isRelease = ($Profile -eq 'release')
$cargoArgs = @('build', '-p', 'glass-ffi')
if ($isRelease) {
    $cargoArgs += '--release'
}

Push-Location -LiteralPath $root
try {
    if (-not $SkipJniLibs) {
        if (-not (Get-Command cargo-ndk -ErrorAction SilentlyContinue)) {
            throw "cargo-ndk is required on PATH. Install via: cargo install cargo-ndk"
        }
        [void][IO.Directory]::CreateDirectory($jniOut)
        Write-Host "Building Android JNI libs ($Profile, API $MinApiLevel) -> $jniOut"
        & cargo ndk `
            -t arm64-v8a `
            -t armeabi-v7a `
            -t x86_64 `
            -P $MinApiLevel `
            -o $jniOut `
            @cargoArgs
        if ($LASTEXITCODE -ne 0) {
            throw "cargo ndk build failed with exit code $LASTEXITCODE"
        }
    }

    if (-not $SkipBindgen) {
        Write-Host "Building host glass-ffi cdylib for UniFFI metadata..."
        & cargo @cargoArgs --target-dir $targetDir
        if ($LASTEXITCODE -ne 0) {
            throw "Host glass-ffi build failed with exit code $LASTEXITCODE"
        }

        $profileDir = if ($isRelease) { 'release' } else { 'debug' }
        $hostLib = if ($IsWindows -or $env:OS -eq 'Windows_NT') {
            Join-Path $targetDir "$profileDir/glass_ffi.dll"
        } elseif ($IsMacOS) {
            Join-Path $targetDir "$profileDir/libglass_ffi.dylib"
        } else {
            Join-Path $targetDir "$profileDir/libglass_ffi.so"
        }

        if (-not (Test-Path -LiteralPath $hostLib)) {
            throw "Expected host cdylib not found at $hostLib"
        }

        [void][IO.Directory]::CreateDirectory($kotlinOut)
        Write-Host "Regenerating UniFFI Kotlin bindings -> $kotlinOut"
        & cargo run -p glass-ffi --features cli --bin uniffi-bindgen -- `
            generate `
            --library $hostLib `
            --crate glass_ffi `
            --language kotlin `
            --config $uniffiConfig `
            --out-dir $kotlinOut `
            --no-format
        if ($LASTEXITCODE -ne 0) {
            throw "uniffi-bindgen failed with exit code $LASTEXITCODE"
        }
    }
} finally {
    Pop-Location
}

Write-Host "Android FFI build complete."
