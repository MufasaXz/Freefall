#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
mkdir -p app/model
source_file=app/model/whisper-source.tar.gz
test -f "$source_file" || curl --retry 3 -fsSL https://codeload.github.com/ggml-org/whisper.cpp/tar.gz/refs/tags/v1.9.6 -o "$source_file"
echo "7ab15dc88022d2425ad94dcffd8abbf1b6d7018089b4e48d6b40780738e0b445  $source_file" | sha256sum -c -
tar xzf "$source_file" -C app/model

# Offline neural replies. Pin the runtime. The app downloads data files during setup.
cd app/model
test -f sherpa-1.12.30.aar || curl --retry 3 -fsSL https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.12.30/sherpa-onnx-static-link-onnxruntime-1.12.30.aar -o sherpa-1.12.30.aar
echo "6db012a1f62eb401371253f75366f8ffe8b906b6e11d18ce3f90b8415dcc3fa5  sherpa-1.12.30.aar" | sha256sum -c -

# Detect speech on the phone before a microphone tap is sent for transcription.
mkdir -p activity
test -f activity/silero_vad.onnx || curl --retry 3 -fsSL https://raw.githubusercontent.com/snakers4/silero-vad/v6.2/src/silero_vad/data/silero_vad.onnx -o activity/silero_vad.onnx
echo "1a153a22f4509e292a94e67d6f9b85e8deb25b4988682b7e174c65279d8788e3  activity/silero_vad.onnx" | sha256sum -c -
