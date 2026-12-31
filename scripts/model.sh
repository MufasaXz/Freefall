#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
mkdir -p app/model

# Speech recognition on the phone. Git checks the pinned commit. Its models are left out: the app downloads those.
speech=c2e03f26442ab2e4b9e14c3919a85eede2f86d84
if [ "$(git -C app/model/tinyasr rev-parse HEAD 2>/dev/null)" != "$speech" ]; then
    rm -rf app/model/tinyasr
    git init -q app/model/tinyasr
    (
        cd app/model/tinyasr
        git remote add origin https://github.com/dkaraush/tinyasr
        git sparse-checkout set --no-cone /src/ /include/ /Cargo.toml /LICENSE
        git fetch -q --depth 1 --filter=blob:none origin "$speech"
        git checkout -q FETCH_HEAD
    )
fi

# Offline neural replies. Pin the runtime. The app downloads data files during setup.
cd app/model
test -f sherpa-1.12.30.aar || curl --retry 3 -fsSL https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.12.30/sherpa-onnx-static-link-onnxruntime-1.12.30.aar -o sherpa-1.12.30.aar
echo "6db012a1f62eb401371253f75366f8ffe8b906b6e11d18ce3f90b8415dcc3fa5  sherpa-1.12.30.aar" | sha256sum -c -

# Detect speech on the phone before a microphone tap is sent for transcription.
mkdir -p activity
test -f activity/silero_vad.onnx || curl --retry 3 -fsSL https://raw.githubusercontent.com/snakers4/silero-vad/v6.2/src/silero_vad/data/silero_vad.onnx -o activity/silero_vad.onnx
echo "1a153a22f4509e292a94e67d6f9b85e8deb25b4988682b7e174c65279d8788e3  activity/silero_vad.onnx" | sha256sum -c -
