#!/usr/bin/env bash
# Generates the Android release keystore and credentials OUTSIDE the repository.
# Refuses to overwrite existing signing material.
#
# Usage: scripts/release/generate-signing-key.sh
# Env:   SIGNING_DIR (default ~/.config/pill-reminder/signing)
#        KEY_ALIAS   (default pillreminder)
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib.sh
source "$SCRIPT_DIR/lib.sh"

require_cmd keytool
require_cmd openssl

KEY_ALIAS="${KEY_ALIAS:-pillreminder}"
KEYSTORE="$SIGNING_DIR/release.keystore"
ENV_FILE="$SIGNING_DIR/signing.env"
B64_FILE="$SIGNING_DIR/release.keystore.b64"

if [ -e "$KEYSTORE" ] || [ -e "$ENV_FILE" ]; then
  echo "ERROR: signing material already exists in $SIGNING_DIR" >&2
  echo "Refusing to overwrite it. Move it aside or set SIGNING_DIR to a new directory." >&2
  exit 1
fi

umask 077
mkdir -p "$SIGNING_DIR"
chmod 700 "$SIGNING_DIR"

# Random 48-character hex password (used for both store and key: PKCS12 requires them to match).
password="$(openssl rand -hex 24)"

KEYSTORE_PASSWORD="$password" keytool -genkeypair -v \
  -keystore "$KEYSTORE" \
  -storetype PKCS12 \
  -alias "$KEY_ALIAS" \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -storepass:env KEYSTORE_PASSWORD \
  -keypass:env KEYSTORE_PASSWORD \
  -dname "CN=Pill Reminder, OU=Mobile, O=Pill Reminder, C=US"

# Portable single-line base64 (works on GNU and BSD/macOS base64).
base64 < "$KEYSTORE" | tr -d '\n' > "$B64_FILE"

cat > "$ENV_FILE" <<EOF
# Pill Reminder release signing credentials — keep OUT of git.
# Sourced by scripts/release/upload-github-secrets.sh
KEY_ALIAS='$KEY_ALIAS'
KEYSTORE_PASSWORD='$password'
KEY_PASSWORD='$password'
EOF

chmod 600 "$KEYSTORE" "$B64_FILE" "$ENV_FILE"

echo
echo "Created release signing material in $SIGNING_DIR (mode 700, files mode 600):"
echo "  release.keystore"
echo "  release.keystore.b64"
echo "  signing.env"
echo
echo "Certificate fingerprint:"
KEYSTORE_PASSWORD="$password" keytool -list -v \
  -keystore "$KEYSTORE" \
  -storepass:env KEYSTORE_PASSWORD \
  -alias "$KEY_ALIAS" 2>/dev/null | sed -n '/SHA256:/p' | head -n 1 || true
echo
echo "Next steps:"
echo "  1. Back up the encrypted archive: scripts/release/backup-signing.sh"
echo "  2. Upload the secrets to GitHub:  scripts/release/upload-github-secrets.sh --repo OWNER/REPO"
