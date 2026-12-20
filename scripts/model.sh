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
