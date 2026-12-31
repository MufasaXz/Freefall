#!/usr/bin/env bash
# Builds the speech library for every kind of phone. Needs Rust with its Android targets, CMake and Ninja.
set -eu
cd "$(dirname "$0")/.."
root="$PWD"
ndk="${ANDROID_NDK_HOME:-${ANDROID_HOME}/ndk/28.2.13676358}"
command -v cargo >/dev/null || PATH="${CARGO_HOME:-$HOME/.cargo}/bin:$PATH"
build() {
    local abi=$1 target flags dst
    case $abi in
        arm64-v8a) target=aarch64-linux-android flags="" ;;
        armeabi-v7a) target=armv7-linux-androideabi flags="-C target-feature=+neon" ;;
        x86_64) target=x86_64-linux-android flags="" ;;
    esac
    (
        cd app/model/tinyasr
        RUSTFLAGS="$flags" CARGO_TARGET_DIR="$root/app/build/speech/$abi" \
            cargo rustc --lib --release --features c-api --crate-type staticlib --target "$target"
    )
    dst="app/build/speech/$abi/link"
    cmake -S app/src/main/cpp -B "$dst" -G Ninja \
        -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-29 -DANDROID_STL=c++_static \
        -DTINYASR="$root/app/build/speech/$abi/$target/release/libtinyasr.a" \
        -DCMAKE_BUILD_TYPE=Release
    cmake --build "$dst" --target freefall_audio
    mkdir -p "app/build/generated/native/$abi"
    cp "$dst/libfreefall_audio.so" "app/build/generated/native/$abi/"
}

# Each kind of phone has its own folder, so they are built side by side.
jobs=()
for abi in arm64-v8a armeabi-v7a x86_64; do
    build "$abi" &
    jobs+=($!)
done
for job in "${jobs[@]}"; do wait "$job"; done
