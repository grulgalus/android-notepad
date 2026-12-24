#!/usr/bin/env sh
# Stáhne Python runtime (Pyodide) do assets, aby ho APK obsahovalo.
set -e
V=0.26.4
D="$(dirname "$0")/../app/src/main/assets/pyodide"
mkdir -p "$D"
for f in pyodide.js pyodide.asm.js pyodide.asm.wasm python_stdlib.zip pyodide-lock.json; do
  if [ ! -s "$D/$f" ]; then
    curl -fL -o "$D/$f.tmp" "https://cdn.jsdelivr.net/pyodide/v$V/full/$f"
    mv "$D/$f.tmp" "$D/$f"
  fi
done
