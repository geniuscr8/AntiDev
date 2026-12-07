#!/usr/bin/env bash
# generate-signing-keystore.sh — create the AntiDev signing keystore OUTSIDE the repo
# and print the commands that register it as GitHub Actions secrets.
#
# The keystore and its passwords are written to ${ANTIDEV_SIGNING_DIR:-~/logs/antidev-signing}
# with 0600 permissions. Nothing secret ever enters the git repository: CI receives the
# keystore only through the ANTIDEV_KEYSTORE_* / RELEASE_KEYSTORE_BASE64 secrets.
# Refuses to overwrite an existing keystore (losing it means a new signing identity).
set -euo pipefail

SIGNING_DIR="${ANTIDEV_SIGNING_DIR:-$HOME/logs/antidev-signing}"
KEYSTORE="$SIGNING_DIR/antidev.jks"
PASSWORDS="$SIGNING_DIR/passwords.env"
ALIAS="antidev"

command -v keytool >/dev/null 2>&1 || { echo "keytool not found — install a JDK first" >&2; exit 1; }
command -v openssl >/dev/null 2>&1 || { echo "openssl not found" >&2; exit 1; }

mkdir -p "$SIGNING_DIR"
chmod 700 "$SIGNING_DIR"
if [ -e "$KEYSTORE" ]; then
    echo "Refusing to overwrite existing keystore: $KEYSTORE" >&2
    echo "Move it aside yourself if you really mean to rotate the signing key." >&2
    exit 1
fi

STORE_PW="$(openssl rand -hex 24)"
# PKCS12 keystores protect the private key with the store password (a separate
# key password is a JKS-only concept), so both secrets carry the same value.
KEY_PW="$STORE_PW"
printf 'ANTIDEV_KEYSTORE_PASSWORD=%s\nANTIDEV_KEY_PASSWORD=%s\nANTIDEV_KEY_ALIAS=%s\n' \
    "$STORE_PW" "$KEY_PW" "$ALIAS" > "$PASSWORDS"
chmod 600 "$PASSWORDS"

keytool -genkeypair -keystore "$KEYSTORE" -alias "$ALIAS" -keyalg RSA -keysize 4096 \
    -validity 10000 -storepass "$STORE_PW" -keypass "$KEY_PW" \
    -dname "CN=AntiDev, OU=AntiDev, O=AntiDev, L=Unknown, ST=Unknown, C=US" >/dev/null 2>&1
chmod 600 "$KEYSTORE"

echo "created:  $KEYSTORE"
echo "passwords: $PASSWORDS (keep this file safe — it is the only copy)"
keytool -list -v -keystore "$KEYSTORE" -storepass "$STORE_PW" 2>/dev/null | grep -E 'Alias name|SHA256:' || true
echo
echo "Register on GitHub (run from anywhere; passwords are read from $PASSWORDS):"
echo "  set -a; . \"$PASSWORDS\"; set +a"
echo "  printf '%s' \"\$ANTIDEV_KEYSTORE_PASSWORD\" | gh secret set ANTIDEV_KEYSTORE_PASSWORD --repo geniuscr8/AntiDev"
echo "  printf '%s' \"\$ANTIDEV_KEY_PASSWORD\"      | gh secret set ANTIDEV_KEY_PASSWORD --repo geniuscr8/AntiDev"
echo "  base64 -w0 \"$KEYSTORE\" | gh secret set ANTIDEV_KEYSTORE_BASE64 --repo geniuscr8/AntiDev"
echo "  base64 -w0 \"$KEYSTORE\" | gh secret set RELEASE_KEYSTORE_BASE64 --repo geniuscr8/AntiDev"
echo
echo "For local builds, copy keystore.properties.template to keystore.properties"
echo "and point antidev.keystore.path at $KEYSTORE (or symlink it to app/antidev.jks)."
