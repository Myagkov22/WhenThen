#!/bin/bash
# Перепідписує APK новим ключем. KEY – файл PKCS12, SIGNING_KEY_PASSWORD – пароль до нього.
set -euo pipefail
SIGNER=$(ls "$ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -1)
export SIGNING_KEY_PASSWORD
# Старі apksigner не мають цього параметра й самі міняють ключ з Android 9 (SDK 28).
ROTATION=()
HELP=$("$SIGNER" sign --help 2>/dev/null || true)
if [[ "$HELP" == *--rotation-min-sdk-version* ]]; then
  ROTATION=(--rotation-min-sdk-version 28)
fi
"$SIGNER" sign --lineage "${LINEAGE:-app/signing.lineage}" "${ROTATION[@]}" \
  --ks app/whenthen.keystore --ks-key-alias whenthen --ks-pass pass:whenthen123 \
  --next-signer --ks "$KEY" --ks-key-alias whenthen --ks-pass env:SIGNING_KEY_PASSWORD "$1"
"$SIGNER" verify --print-certs --min-sdk-version 28 "$1" | grep SHA-256
