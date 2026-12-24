#!/bin/bash
# Перепідписує APK новим ключем. KEY – файл PKCS12, SIGNING_KEY_PASSWORD – пароль до нього.
set -euo pipefail
SIGNER=$(ls "$ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -1)
export SIGNING_KEY_PASSWORD
"$SIGNER" sign --lineage "${LINEAGE:-app/signing.lineage}" --rotation-min-sdk-version 28 \
  --ks app/whenthen.keystore --ks-key-alias whenthen --ks-pass pass:whenthen123 \
  --next-signer --ks "$KEY" --ks-key-alias whenthen --ks-pass env:SIGNING_KEY_PASSWORD "$1"
"$SIGNER" verify --print-certs --min-sdk-version 28 "$1" | grep SHA-256
