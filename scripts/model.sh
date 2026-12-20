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
