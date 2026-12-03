#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
OUT="StarlightCamera-sweet-KSU-v1.0.0.zip"
rm -f "$OUT"
zip -r "$OUT" module.prop post-fs-data.sh customize.sh
echo "Built KernelSU module: $(pwd)/$OUT"
