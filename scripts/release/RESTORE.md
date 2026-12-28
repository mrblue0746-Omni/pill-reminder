# Pill Reminder release signing backup — restore guide

Each backup is a `7z` archive encrypted with AES-256 and encrypted headers (`-mhe=on`).
Backups are uploaded to both rclone remotes:

- `gdrive:server-backups/pill-reminder-signing/`
- `pikpak:server-backups/pill-reminder-signing/`

The archive contains:

- `release.keystore` — Android release signing keystore (PKCS12, RSA 4096)
- `release.keystore.b64` — single-line base64 of the keystore (for GitHub Actions)
- `signing.env` — keystore/key passwords and alias
- `RESTORE.md` — this guide
- `backup-info.txt` — backup timestamp, archive name and certificate SHA-256

The plain `RESTORE.md` is also uploaded next to each archive in the remote directory.

## Where is the 7z passphrase?

The passphrase is **not** in the repository and **not** inside the archive. On the backup server it
is stored outside the repo, mode `600`, at:

```text
~/.config/pill-reminder/7z-backup-passphrase.txt
```

View it with:

```bash
cat ~/.config/pill-reminder/7z-backup-passphrase.txt
```

Move it to a password manager and delete the local copy when convenient. Without the passphrase
the archive cannot be decrypted or listed.

## Restore steps (fresh machine / server)

### 1. Install tools

```bash
sudo apt-get update
sudo apt-get install -y rclone 7zip gh openjdk-17-jdk-headless
```

### 2. Configure rclone access

On the original server, rclone is configured for `root` at `/root/.config/rclone/rclone.conf`;
prefix rclone commands with `sudo -n` there. On a new machine, configure the `gdrive`/`pikpak`
remotes with `rclone config` (or copy the root config securely) and verify with:

```bash
sudo -n rclone listremotes   # or: rclone listremotes
```

### 3. Download the latest backup archive

```bash
sudo -n rclone lsf gdrive:server-backups/pill-reminder-signing
# Alternate remote: pikpak:server-backups/pill-reminder-signing

ARCHIVE=pill-reminder-signing-YYYYMMDDTHHMMSSZ.7z   # replace with latest listed name
sudo -n rclone copyto "gdrive:server-backups/pill-reminder-signing/$ARCHIVE" "./$ARCHIVE"
sudo chown "$USER:$USER" "./$ARCHIVE"
```

If your user has its own rclone config, omit `sudo -n`.

### 4. Extract (prompts for the 7z passphrase)

```bash
mkdir -p ./restored-signing
7z x "./$ARCHIVE" -o./restored-signing
```

Check `restored-signing/backup-info.txt` for the certificate SHA-256 recorded at backup time.

### 5. Install the signing material outside the repo

```bash
mkdir -p ~/.config/pill-reminder/signing
chmod 700 ~/.config/pill-reminder ~/.config/pill-reminder/signing
install -m 600 restored-signing/release.keystore ~/.config/pill-reminder/signing/
install -m 600 restored-signing/release.keystore.b64 ~/.config/pill-reminder/signing/
install -m 600 restored-signing/signing.env ~/.config/pill-reminder/signing/
chmod 600 ~/.config/pill-reminder/signing/*
```

### 6. Verify the keystore

```bash
cd ~/.config/pill-reminder/signing
set -a; source ./signing.env; set +a
KEYSTORE_PASSWORD="$KEYSTORE_PASSWORD" keytool -list -v \
  -keystore ./release.keystore \
  -storepass:env KEYSTORE_PASSWORD \
  -alias "$KEY_ALIAS" | sed -n '/SHA256:/p' | head -1
```

The fingerprint should match `backup-info.txt`. Remove the temporary extraction directory and
downloaded archive when done:

```bash
rm -rf ./restored-signing "./$ARCHIVE"
```

### 7. Restore the repo, GitHub secrets and release build

```bash
git clone https://github.com/mrblue0746-Omni/pill-reminder.git
cd pill-reminder

git config core.hooksPath .githooks
gh auth login
./scripts/release/upload-github-secrets.sh --repo mrblue0746-Omni/pill-reminder

gh workflow run release.yml --repo mrblue0746-Omni/pill-reminder -f version=vX.Y.Z
```

Restore the backup config on the new machine by copying
`scripts/release/backup.conf.example` to `~/.config/pill-reminder/backup.env` (mode `600`),
setting `RCLONE_REMOTES` and `RCLONE_USE_SUDO` as appropriate. Then future backups work with:

```bash
./scripts/release/backup-signing.sh
```

## Security notes

- Never commit `release.keystore`, `*.b64`, `signing.env`, `*.7z` archives or the passphrase.
- The repository `.gitignore` and `.githooks/pre-commit` block these files.
- Keep the passphrase in a separate place from the encrypted backup (password manager).
- Losing the keystore or its passwords means you cannot sign updates that existing installs accept.
