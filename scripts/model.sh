#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
mkdir -p app/model
model=app/model/voice.zip
test -f "$model" || curl --retry 3 -fsSL https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip -o "$model"
echo "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498  $model" | sha256sum -c -
source_file=app/model/whisper-source.tar.gz
weights=app/model/commands.bin
test -f "$source_file" || curl --retry 3 -fsSL https://codeload.github.com/ggml-org/whisper.cpp/tar.gz/refs/tags/v1.9.6 -o "$source_file"
test -f "$weights" || curl --retry 3 -fsSL https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base.en-q5_1.bin -o "$weights"
echo "7ab15dc88022d2425ad94dcffd8abbf1b6d7018089b4e48d6b40780738e0b445  $source_file" | sha256sum -c -
echo "4baf70dd0d7c4247ba2b81fafd9c01005ac77c2f9ef064e00dcf195d0e2fdd2f  $weights" | sha256sum -c -
tar xzf "$source_file" -C app/model

# Offline neural replies. Pin both the runtime and the model archive.
cd app/model
test -f sherpa-1.12.30.aar || curl --retry 3 -fsSL https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.12.30/sherpa-onnx-static-link-onnxruntime-1.12.30.aar -o sherpa-1.12.30.aar
test -f voice.tar.bz2 || curl --retry 3 -fsSL https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-ljspeech-medium.tar.bz2 -o voice.tar.bz2
echo "6db012a1f62eb401371253f75366f8ffe8b906b6e11d18ce3f90b8415dcc3fa5  sherpa-1.12.30.aar" | sha256sum -c -
echo "3dfb4b759d8be032a4903a9538d128b0fda2a06ab1de6cbc2d93a97e2dd83dba  voice.tar.bz2" | sha256sum -c -
tar xjf voice.tar.bz2
