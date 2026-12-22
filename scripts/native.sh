#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
ndk="${ANDROID_NDK_HOME:-${ANDROID_HOME}/ndk/28.2.13676358}"
for abi in arm64-v8a armeabi-v7a x86_64; do
    dst="app/build/whisper/$abi"
    cmake -S app/src/main/cpp -B "$dst" -G Ninja \
        -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-29 -DANDROID_STL=c++_static \
        -DCMAKE_BUILD_TYPE=Release
    cmake --build "$dst" --target freefall_audio -j 10
    mkdir -p "app/build/generated/native/$abi"
    cp "$dst/libfreefall_audio.so" "app/build/generated/native/$abi/"
done
