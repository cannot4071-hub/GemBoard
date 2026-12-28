#!/usr/bin/env bash
# Black-box statistics cannot spot a well-mixed but guessable PRNG (e.g. seeded
# with the time), so also check which random functions the library imports.
set -euo pipefail
tmp=$(mktemp -d)
unzip -q app/build/outputs/apk/debug/app-debug.apk 'lib/x86_64/libgemboard.so' -d "$tmp"
symbols=$(nm -D --undefined-only "$tmp/lib/x86_64/libgemboard.so" | awk '{print $NF}' | sed 's/@.*//')
grep -qx arc4random_uniform <<<"$symbols" || { echo "FAIL: arc4random_uniform is not used"; exit 1; }
if grep -xE 's?rand(_r|om|om_r)?|srandom(_r)?|[dejlmns]rand48(_r)?' <<<"$symbols"; then
  echo "FAIL: predictable PRNG imported"; exit 1
fi
echo "OK"
