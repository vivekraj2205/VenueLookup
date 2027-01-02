#!/usr/bin/env bash
# Development/build only. No request or customer data is sent to these artifact sources.
# Stage into a fresh operator-owned directory; the Vite build independently checks all SHA-256 values.
set -euo pipefail
dest="${1:?usage: stage-semantic-assets.sh NEW_DIRECTORY}"
mkdir "$dest"
dest="$(realpath "$dest")"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
base=https://huggingface.co/Xenova/all-MiniLM-L6-v2/resolve/cb3d680149bf9a3209564e1b27ab3bb355b65707
curl -fsSL "$base/tokenizer.json" -o "$dest/tokenizer.json"
curl -fsSL "$base/tokenizer_config.json" -o "$dest/tokenizer_config.json"
curl -fsSL "$base/onnx/model_quantized.onnx" -o "$dest/model_quantized.onnx"
curl -fsSL "$base/README.md" -o "$dest/MODEL-CARD.md"
curl -fsSL https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2/resolve/1110a243fdf4706b3f48f1d95db1a4f5529b4d41/README.md -o "$dest/ORIGINAL-MODEL-CARD.md"
(
  cd "$work"
  npm pack --ignore-scripts @huggingface/tokenizers@0.3.0
  npm pack --ignore-scripts onnxruntime-web@1.31.1
  tar -xOzf huggingface-tokenizers-0.3.0.tgz package/dist/tokenizers.min.mjs > "$dest/tokenizers.min.mjs"
  tar -xOzf huggingface-tokenizers-0.3.0.tgz package/LICENSE > "$dest/TOKENIZERS-LICENSE.txt"
  for file in ort.wasm.min.mjs ort-wasm-simd-threaded.mjs ort-wasm-simd-threaded.wasm; do
    tar -xOzf onnxruntime-web-1.31.1.tgz "package/dist/$file" > "$dest/$file"
  done
)
curl -fsSL https://raw.githubusercontent.com/microsoft/onnxruntime/v1.31.1/LICENSE -o "$dest/ONNXRUNTIME-LICENSE.txt"
curl -fsSL https://raw.githubusercontent.com/microsoft/onnxruntime/v1.31.1/ThirdPartyNotices.txt -o "$dest/ONNXRUNTIME-NOTICES.txt"
echo 'Assets staged. Vite verifies against frontend-ops/semantic-assets.json before emitting any semantic build.'
