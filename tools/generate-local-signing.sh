#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
KEYSTORE="$ROOT/.signing/lattice-local.jks"
if [[ -e "$KEYSTORE" ]]; then
  printf '%s\n' "Existing local signing key preserved: $KEYSTORE"
  exit 0
fi
command -v keytool >/dev/null || { printf '%s\n' 'JDK keytool is required.' >&2; exit 1; }
mkdir -p "$ROOT/.signing"
export LATTICE_STORE_PASSWORD="${LATTICE_STORE_PASSWORD:-local-development-only}"
export LATTICE_KEY_PASSWORD="${LATTICE_KEY_PASSWORD:-local-development-only}"
keytool -genkeypair -noprompt -keystore "$KEYSTORE" -storetype JKS \
  -storepass:env LATTICE_STORE_PASSWORD -keypass:env LATTICE_KEY_PASSWORD \
  -alias lattice -keyalg RSA -keysize 3072 -validity 3650 \
  -dname 'CN=Lattice Local Development, O=Lattice Development, C=US'
chmod 600 "$KEYSTORE"
printf '%s\n' 'Created a local-development key. Do not use it for production distribution.'
