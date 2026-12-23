#!/usr/bin/env bash
# Scarica ciò che non sta nel repository: LAME e i modelli. Poi rigenera il catalogo.
# Serve: bash, curl, python3 con: pip install onnx onnxruntime safetensors numpy sentencepiece
set -euo pipefail
cd "$(dirname "$0")/.."
W=${1:-build/modelli}; mkdir -p "$W"/{kevin,off,voci,nuovi,st3}
HF=https://huggingface.co
get() { [ -s "$2" ] || curl -fL --retry 5 -o "$2" "$1"; }

if [ ! -d app/src/main/cpp/lame ]; then
  get https://deb.debian.org/debian/pool/main/l/lame/lame_3.100.orig.tar.gz "$W/lame.tgz"
  echo "ddfe36cab873794038ae2c1210557ad34857a4b6bdc515785d1da9e175b1da1e  $W/lame.tgz" | sha256sum -c -
  mkdir -p app/src/main/cpp/lame && tar xzf "$W/lame.tgz" -C app/src/main/cpp/lame --strip-components=1
fi
K=$HF/KevinAHM/pocket-tts-onnx/resolve/58a6d00cf13d239b6748cb0769f35c580a8f606c/onnx/italian
for f in flow_lm_main.onnx flow_lm_flow.onnx mimi_decoder.onnx text_conditioner.onnx bundle.json; do get $K/$f "$W/kevin/$f"; done
O=$HF/kyutai/pocket-tts-without-voice-cloning/resolve/main/languages/italian
get $O/model.safetensors "$W/off/model.safetensors"; get $O/tokenizer.json "$W/off/tokenizer.json"
V="stuart_bell caro_davy alba charles giovanni michael azelma vera anna jane"
for v in $V; do get $O/embeddings/$v.safetensors "$W/voci/$v.safetensors"; done
S=$HF/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/cca5a0e6c96e1d2c720986bf7e75fcc81dee3ae4
for f in duration_predictor.int8.onnx text_encoder.int8.onnx vector_estimator.int8.onnx vocoder.int8.onnx unicode_indexer.bin voice.bin; do get $S/$f "$W/st3/$f"; done
python3 tools/aggiorna_pocket.py "$W/kevin" "$W/off/model.safetensors" "$W/nuovi" 512
A=app/src/main/assets/models/pocket-it
python3 tools/crea_pacchetto.py "$W/nuovi" "$W/off/tokenizer.json" "$W/kevin/bundle.json" "$W/voci" $A $V
python3 tools/genera_catalogo.py $A "$W/st3" app/src/main/java/it/voxlibro/app/engine/ModelData.kt
echo "Pronto. Ora: ./gradlew assembleOfflineRelease"
