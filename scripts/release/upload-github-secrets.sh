#!/usr/bin/env bash
# Uploads the release signing secrets to GitHub Actions using the gh CLI.
# Secret values are piped over stdin (never passed as command-line arguments).
#
# Usage: scripts/release/upload-github-secrets.sh [--repo OWNER/REPO] [--dry-run]
# Env:   SIGNING_DIR (default ~/.config/pill-reminder/signing)
#        GH_REPO     fallback repo if --repo is not provided
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib.sh
source "$SCRIPT_DIR/lib.sh"

REPO="${GH_REPO:-}"
DRY_RUN=0

usage() {
  cat <<'EOF'
Usage: upload-github-secrets.sh [--repo OWNER/REPO] [--dry-run]

Uploads RELEASE_KEYSTORE_BASE64, RELEASE_KEYSTORE_PASSWORD, RELEASE_KEY_ALIAS and
RELEASE_KEY_PASSWORD as GitHub Actions repository secrets via the gh CLI.

Options:
  -R, --repo OWNER/REPO  Target repository (default: GH_REPO or current git repo)
      --dry-run          Validate local files and print what would be uploaded
  -h, --help             Show this help
EOF
}

while [ "$#" -gt 0 ]; do
  case "$1" in
    -R|--repo)
      if [ "$#" -lt 2 ]; then
        echo "ERROR: --repo requires OWNER/REPO" >&2
        exit 2
      fi
      REPO="$2"
      shift 2
      ;;
    --dry-run)
      DRY_RUN=1
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "ERROR: unknown argument: $1" >&2
      usage >&2
      exit 2
      ;;
  esac
done

if [ ! -f "$SIGNING_DIR/signing.env" ] || [ ! -f "$SIGNING_DIR/release.keystore" ]; then
  echo "ERROR: signing material not found in $SIGNING_DIR" >&2
  echo "Run scripts/release/generate-signing-key.sh first." >&2
  exit 1
fi

# shellcheck disable=SC1091
set -a
# shellcheck disable=SC1090
source "$SIGNING_DIR/signing.env"
set +a

b64_file="$SIGNING_DIR/release.keystore.b64"
if [ ! -f "$b64_file" ]; then
  base64 < "$SIGNING_DIR/release.keystore" | tr -d '\n' > "$b64_file"
  chmod 600 "$b64_file"
fi

KEYSTORE_BASE64="$(cat "$b64_file")"

for name in KEYSTORE_BASE64 KEYSTORE_PASSWORD KEY_ALIAS KEY_PASSWORD; do
  if [ -z "${!name:-}" ]; then
    echo "ERROR: $name is empty in $SIGNING_DIR/signing.env" >&2
    exit 1
  fi
done

require_cmd gh

if [ -z "$REPO" ]; then
  REPO="$(gh repo view --json nameWithOwner -q .nameWithOwner 2>/dev/null || true)"
fi

if [ -z "$REPO" ]; then
  echo "ERROR: could not determine the GitHub repository." >&2
  echo "Pass --repo OWNER/REPO or run this from a cloned repository with a GitHub remote." >&2
  exit 1
fi

if [ "$DRY_RUN" = 1 ]; then
  echo "Dry run: would upload 4 Actions secrets to $REPO:"
  echo "  RELEASE_KEYSTORE_BASE64"
  echo "  RELEASE_KEYSTORE_PASSWORD"
  echo "  RELEASE_KEY_ALIAS"
  echo "  RELEASE_KEY_PASSWORD"
  echo "Repository check skipped in dry-run mode."
  exit 0
fi

if ! gh auth status >/dev/null 2>&1; then
  echo "ERROR: gh is not authenticated. Run: gh auth login" >&2
  exit 1
fi

if ! gh repo view "$REPO" --json nameWithOwner -q .nameWithOwner >/dev/null 2>&1; then
  echo "ERROR: cannot access repository '$REPO' with the current gh login." >&2
  exit 1
fi

# Values go over stdin so they do not show up in process listings or shell history.
printf '%s' "$KEYSTORE_BASE64" | gh secret set RELEASE_KEYSTORE_BASE64 --repo "$REPO" >/dev/null
printf '%s' "$KEYSTORE_PASSWORD" | gh secret set RELEASE_KEYSTORE_PASSWORD --repo "$REPO" >/dev/null
printf '%s' "$KEY_ALIAS" | gh secret set RELEASE_KEY_ALIAS --repo "$REPO" >/dev/null
printf '%s' "$KEY_PASSWORD" | gh secret set RELEASE_KEY_PASSWORD --repo "$REPO" >/dev/null

echo "Uploaded 4 Actions secrets to $REPO."
echo "Current Actions secrets (names only):"
gh secret list --repo "$REPO" --app actions | grep -E '^RELEASE_' || true
