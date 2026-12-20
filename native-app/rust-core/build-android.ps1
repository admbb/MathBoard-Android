param([string]$Ndk = $env:ANDROID_NDK_HOME, [string]$TargetDir = "$PSScriptRoot/target")
$ErrorActionPreference = "Stop"
$bin = "$Ndk/toolchains/llvm/prebuilt/windows-x86_64/bin"
if (!(Test-Path "$bin/clang.exe")) { throw 'Set ANDROID_NDK_HOME or pass -Ndk' }
$oldLinker = $env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER
$oldFlags = $env:RUSTFLAGS
try {
    $env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER = "$bin/clang.exe"
    $env:RUSTFLAGS = '-C link-arg=--target=aarch64-linux-android29 -C link-arg=-Wl,-z,max-page-size=16384'
    cargo build --locked --manifest-path "$PSScriptRoot/Cargo.toml" --target-dir $TargetDir --target aarch64-linux-android --release
    if ($LASTEXITCODE) { throw 'ARM64 build failed' }
    $lib = "$TargetDir/aarch64-linux-android/release/libmathboard_core.so"
    $loads = & "$bin/llvm-readelf.exe" -lW $lib | Select-String '^\s*LOAD\s'
    $loads
    if ($LASTEXITCODE -or !$loads -or ($loads | Where-Object { $_.Line -notmatch '0x4000\s*$' })) { throw 'Expected 16 KB alignment' }
    Copy-Item -LiteralPath $lib -Destination "$PSScriptRoot/../core/math/src/main/jniLibs/arm64-v8a/"
} finally {
    $env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER = $oldLinker
    $env:RUSTFLAGS = $oldFlags
}
