#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")" && pwd)
ndk=${1:-${ANDROID_NDK_HOME:-}}
target=${2:-"$root/target"}
case "$(uname -s)-$(uname -m)" in
    Linux-x86_64) host=linux-x86_64 ;;
    Darwin-arm64) host=darwin-arm64
        if [[ ! -x "$ndk/toolchains/llvm/prebuilt/$host/bin/clang" ]]; then host=darwin-x86_64; fi ;;
    Darwin-x86_64) host=darwin-x86_64 ;;
    *) echo "Unsupported host" >&2; exit 1 ;;
esac
bin="$ndk/toolchains/llvm/prebuilt/$host/bin"
[[ -x "$bin/clang" && -x "$bin/llvm-readelf" ]] || { echo "Set ANDROID_NDK_HOME or pass the NDK path" >&2; exit 1; }
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$bin/clang"
export RUSTFLAGS='-C link-arg=--target=aarch64-linux-android29 -C link-arg=-Wl,-z,max-page-size=16384'
cargo build --locked --manifest-path "$root/Cargo.toml" --target-dir "$target" --target aarch64-linux-android --release
lib="$target/aarch64-linux-android/release/libmathboard_core.so"
"$bin/llvm-readelf" -lW "$lib" | awk '$1=="LOAD" { print; n++; if ($NF!="0x4000") bad=1 } END { exit (!n || bad) }'
dest="$root/../core/math/src/main/jniLibs/arm64-v8a"
mkdir -p "$dest"
cp "$lib" "$dest/"
