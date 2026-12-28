# shellcheck shell=bash
# Shared paths/helpers for release-signing scripts.
# Signing material is intentionally kept OUTSIDE the git repository.

CONFIG_DIR="${PILL_REMINDER_CONFIG_DIR:-$HOME/.config/pill-reminder}"
SIGNING_DIR="${SIGNING_DIR:-$CONFIG_DIR/signing}"
BACKUP_CONFIG="${BACKUP_CONFIG:-$CONFIG_DIR/backup.env}"

require_cmd() {
  if ! command -v "$1" >/dev/null 2>&1; then
    echo "ERROR: '$1' is not installed or not on PATH." >&2
    exit 1
  fi
}
