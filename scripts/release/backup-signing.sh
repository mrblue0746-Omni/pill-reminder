#!/usr/bin/env bash
# Creates a 7z AES-256 encrypted archive (with encrypted headers) of the release
# signing material and uploads it to one or more rclone destinations.
#
# Usage: scripts/release/backup-signing.sh
# Env:   SIGNING_DIR     (default ~/.config/pill-reminder/signing)
#        BACKUP_CONFIG   (default ~/.config/pill-reminder/backup.env)
#        RCLONE_REMOTES  space-separated rclone destinations (e.g. "gdrive:backups b2:backups")
#        RCLONE_USE_SUDO set to 1 when the rclone config is root-only (/root/.config/rclone/rclone.conf)
#        BACKUP_PASSWORD 7z passphrase (prompted securely if unset; never stored by this script)
#        BACKUP_PASSWORD_FILE read the 7z passphrase from a file (mode 600) instead of prompting
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib.sh
source "$SCRIPT_DIR/lib.sh"

require_cmd 7z
require_cmd rclone

if [ -f "$BACKUP_CONFIG" ]; then
  set -a
  # shellcheck disable=SC1090
  source "$BACKUP_CONFIG"
  set +a
fi

if [ "${RCLONE_USE_SUDO:-0}" = "1" ]; then
  require_cmd sudo
  rclone_cmd=(sudo -n rclone)
else
  rclone_cmd=(rclone)
fi

if [ -n "${RCLONE_REMOTES:-}" ]; then
  destinations_string="$RCLONE_REMOTES"
elif [ -n "${RCLONE_REMOTE:-}" ]; then
  destinations_string="$RCLONE_REMOTE"
else
  echo "ERROR: no rclone destination configured." >&2
  echo "Create $BACKUP_CONFIG with:" >&2
  echo "  RCLONE_REMOTES=\"remote:path/pill-reminder-backups\"" >&2
  echo "List remotes with 'rclone listremotes' or add one with 'rclone config'." >&2
  exit 1
fi

read -r -a destinations <<< "$destinations_string"
if [ "${#destinations[@]}" -eq 0 ]; then
  echo "ERROR: RCLONE_REMOTES is empty." >&2
  exit 1
fi

for file in "$SIGNING_DIR/release.keystore" "$SIGNING_DIR/signing.env" "$SIGNING_DIR/release.keystore.b64"; do
  if [ ! -f "$file" ]; then
    echo "ERROR: missing signing file: $file" >&2
    echo "Run scripts/release/generate-signing-key.sh first." >&2
    exit 1
  fi
done

if [ -z "${BACKUP_PASSWORD:-}" ] && [ -n "${BACKUP_PASSWORD_FILE:-}" ]; then
  if [ ! -r "$BACKUP_PASSWORD_FILE" ]; then
    echo "ERROR: cannot read BACKUP_PASSWORD_FILE: $BACKUP_PASSWORD_FILE" >&2
    exit 1
  fi
  BACKUP_PASSWORD="$(< "$BACKUP_PASSWORD_FILE")"
fi

if [ -z "${BACKUP_PASSWORD:-}" ]; then
  if [ ! -r /dev/tty ]; then
    echo "ERROR: BACKUP_PASSWORD is unset and no terminal is available for prompting." >&2
    exit 1
  fi
  read -rsp "7z backup passphrase (never stored): " BACKUP_PASSWORD < /dev/tty
  echo
  read -rsp "Confirm 7z backup passphrase: " confirm_password < /dev/tty
  echo
  if [ "$BACKUP_PASSWORD" != "$confirm_password" ]; then
    echo "ERROR: passphrases do not match." >&2
    exit 1
  fi
  unset confirm_password
fi

if [ -z "$BACKUP_PASSWORD" ]; then
  echo "ERROR: backup passphrase must not be empty." >&2
  exit 1
fi

umask 077
tmp_dir="$(mktemp -d)"
trap 'rm -rf "$tmp_dir"' EXIT

restore_guide="$SCRIPT_DIR/RESTORE.md"
if [ ! -f "$restore_guide" ]; then
  echo "ERROR: restore guide not found: $restore_guide" >&2
  exit 1
fi

stage_dir="$tmp_dir/stage"
mkdir -p "$stage_dir"
chmod 700 "$stage_dir"
cp "$SIGNING_DIR/release.keystore" "$SIGNING_DIR/signing.env" "$SIGNING_DIR/release.keystore.b64" "$stage_dir/"
cp "$restore_guide" "$stage_dir/RESTORE.md"

timestamp="$(date -u +%Y%m%dT%H%M%SZ)"
archive_name="pill-reminder-signing-${timestamp}.7z"
archive_path="$tmp_dir/$archive_name"
log_file="$tmp_dir/7z.log"

{
  echo "Pill Reminder release signing backup"
  echo "Created (UTC): $timestamp"
  echo "Archive: $archive_name"
  if command -v keytool >/dev/null 2>&1 && [ -f "$SIGNING_DIR/signing.env" ]; then
    (
      set -a
      # shellcheck disable=SC1090
      . "$SIGNING_DIR/signing.env"
      set +a
      fingerprint="$(KEYSTORE_PASSWORD="$KEYSTORE_PASSWORD" keytool -list -v \
        -keystore "$SIGNING_DIR/release.keystore" \
        -storepass:env KEYSTORE_PASSWORD \
        -alias "$KEY_ALIAS" 2>/dev/null | sed -n '/SHA256:/p' | head -n 1 | sed 's/^[[:space:]]*//')"
      echo "Certificate ${fingerprint:-SHA256: unavailable}"
    )
  fi
  echo "Contents: release.keystore, release.keystore.b64, signing.env, RESTORE.md, backup-info.txt"
} > "$stage_dir/backup-info.txt"
chmod 600 "$stage_dir"/*

# 7z reads the password from stdin when -p has no value, avoiding it appearing in process args.
if ! (cd "$stage_dir" && printf '%s\n' "$BACKUP_PASSWORD" | 7z a -t7z -p -mhe=on -mx=9 \
  "$archive_path" release.keystore signing.env release.keystore.b64 RESTORE.md backup-info.txt \
  >"$log_file" 2>&1); then
  cat "$log_file" >&2
  echo "ERROR: 7z failed to create the encrypted archive." >&2
  exit 1
fi

if [ ! -s "$archive_path" ]; then
  echo "ERROR: encrypted archive was not created." >&2
  exit 1
fi

archive_size="$(du -h "$archive_path" | cut -f1)"
echo "Created encrypted 7z archive: $archive_name ($archive_size)"

for dest in "${destinations[@]}"; do
  dest="${dest%/}"
  target="${dest}/${archive_name}"
  echo "Uploading to $target ..."
  "${rclone_cmd[@]}" copyto "$archive_path" "$target"
  "${rclone_cmd[@]}" copyto "$restore_guide" "${dest}/RESTORE.md"
  echo "Uploaded: $target"
  echo "Uploaded: ${dest}/RESTORE.md"
done

echo
echo "Backup complete. Keep the 7z passphrase in a password manager (it is not saved locally)."
echo "Restore example:"
echo "  rclone copyto '${destinations[0]%/}/${archive_name}' ./${archive_name}"
echo "  7z x './${archive_name}' -o./restored-signing"
