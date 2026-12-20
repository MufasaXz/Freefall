#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
mkdir -p app/src/main/assets
model=app/src/main/assets/voice.zip
test -f "$model" || curl --retry 3 -fsSL https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip -o "$model"
echo "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498  $model" | sha256sum -c -
