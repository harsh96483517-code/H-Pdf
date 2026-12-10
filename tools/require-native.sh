#!/usr/bin/env bash
set -euo pipefail

mode="${1:-}"
[[ "$mode" == any || "$mode" == all ]] || { echo "Usage: tools/require-native.sh any|all" >&2; exit 2; }
root="$(cd -P -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
libs="$root/PdfiumAndroid/src/main/libs"
missing=()
present=()
complete=0
for abi in arm64-v8a armeabi-v7a x86 x86_64; do
  found=true
  for library in libc++_shared.so libjniPdfium.so libmodft2.so libmodpdfium.so libmodpng.so; do
    [[ -f "$libs/$abi/$library" ]] || { found=false; break; }
  done
  if [[ "$found" == true ]]; then
    complete=$((complete + 1))
    present+=("$abi")
  else
    missing+=("$abi")
  fi
done
if [[ "$mode" == any && "$complete" -eq 0 ]]; then
  echo "No ABI in PdfiumAndroid/src/main/libs has all its native libraries, run just build-native first." >&2
  exit 1
fi
if [[ "$mode" == all && "${#missing[@]}" -gt 0 ]]; then
  echo "Native libraries are missing for ${missing[*]} in PdfiumAndroid/src/main/libs, a release needs every ABI, run just build-native first." >&2
  exit 1
fi
python3 "$root/build_dependencies/native_stamp.py" "${present[@]}"
