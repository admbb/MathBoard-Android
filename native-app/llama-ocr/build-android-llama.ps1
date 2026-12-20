param([string]$Ndk="$env:ANDROID_HOME/ndk/27.2.12479018")
$ErrorActionPreference="Stop"
$cache = [IO.Path]::GetFullPath("$PSScriptRoot/../../dist")
New-Item -ItemType Directory -Force $cache | Out-Null
$zip="$cache/b8110.zip"
if (!(Test-Path $zip)) { Invoke-WebRequest https://codeload.github.com/ggml-org/llama.cpp/zip/refs/tags/b8110 -OutFile $zip }
if ((Get-FileHash $zip).Hash -ne "AEC224EF4C658816951DB1AEF02395E7635EE7F757C0160ABB4A17AFF8C62BBF"){throw "Invalid llama.cpp archive"}
$src="$cache/llama-src/llama.cpp-b8110"
if (!(Test-Path "$src/CMakeLists.txt")) { Expand-Archive $zip "$cache/llama-src" -Force }
$build="$cache/android-vl"
$chain="$Ndk/build/cmake/android.toolchain.cmake"
if (!(Test-Path $chain)) {
    # Minimal standalone NDK installation with just the LLVM prebuilt toolchain.
    $chain="$cache/arm64-toolchain.cmake"
    $llvm=("$Ndk/toolchains/llvm/prebuilt/windows-x86_64").Replace("\","/")
    @"
set(CMAKE_SYSTEM_NAME Linux)
set(CMAKE_SYSTEM_PROCESSOR aarch64)
set(ANDROID TRUE)
set(CMAKE_SYSROOT "$llvm/sysroot")
set(CMAKE_C_COMPILER "$llvm/bin/clang.exe")
set(CMAKE_CXX_COMPILER "$llvm/bin/clang++.exe")
set(CMAKE_AR "$llvm/bin/llvm-ar.exe")
set(CMAKE_RANLIB "$llvm/bin/llvm-ranlib.exe")
set(CMAKE_C_COMPILER_TARGET aarch64-linux-android29)
set(CMAKE_CXX_COMPILER_TARGET aarch64-linux-android29)
set(CMAKE_SHARED_LINKER_FLAGS_INIT "-static-libstdc++")
"@ | Set-Content -Encoding ascii $chain
}
cmake --fresh -S $PSScriptRoot -B $build -G Ninja "-DLLAMA_SRC=$src" "-DCMAKE_TOOLCHAIN_FILE=$chain" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-29 -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=Release "-DCMAKE_POLICY_VERSION_MINIMUM=3.5"
if($LASTEXITCODE){throw "configure failed"}
cmake --build $build --target mathboard_vl -j 8
if($LASTEXITCODE){throw "compile failed"}
$tools="$Ndk/toolchains/llvm/prebuilt/windows-x86_64/bin"
$so="$build/libmathboard_vl.so"
& "$tools/llvm-strip.exe" --strip-unneeded $so
if($LASTEXITCODE){throw "strip failed"}
$segments=& "$tools/llvm-readelf.exe" -lW $so | Select-String 'LOAD '
if (!$segments -or ($segments | Where-Object {$_ -notmatch '0x4000\s*$'})){throw "Expected 16 KB LOAD alignment"}
$segments
Copy-Item $so "$PSScriptRoot/../feature/ocr/src/main/jniLibs/arm64-v8a/libmathboard_vl.so"
