#!/usr/bin/env bash
set -euo pipefail

APK_PATH=""
AAB_PATH=""
MAPPING_PATH=""
KEYSTORE_PATH_ARG=""
KEY_ALIAS_ARG="upload"
ALLOW_DEBUG="false"
CHECKSUMS_FILE="release-checksums.sha256"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --apk) APK_PATH="$2"; shift 2 ;;
    --aab) AAB_PATH="$2"; shift 2 ;;
    --mapping) MAPPING_PATH="$2"; shift 2 ;;
    --keystore) KEYSTORE_PATH_ARG="$2"; shift 2 ;;
    --alias) KEY_ALIAS_ARG="$2"; shift 2 ;;
    --checksums) CHECKSUMS_FILE="$2"; shift 2 ;;
    --allow-debug) ALLOW_DEBUG="true"; shift ;;
    *) echo "Unknown argument: $1" >&2; exit 2 ;;
  esac
done

TMP_CERT_DIR="$(mktemp -d)"
cleanup() {
  rm -rf "$TMP_CERT_DIR"
}
trap cleanup EXIT

SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/opt/android/sdk}}"
APKSIGNER_BIN=""
AAPT2_BIN=""
if [[ -d "$SDK_ROOT/build-tools" ]]; then
  LATEST_BT="$(ls -1 "$SDK_ROOT/build-tools" | sort -V | tail -n 1)"
  if [[ -n "$LATEST_BT" ]]; then
    BT_DIR="$SDK_ROOT/build-tools/$LATEST_BT"
    if [[ -x "$BT_DIR/apksigner" ]]; then
      APKSIGNER_BIN="$BT_DIR/apksigner"
    elif [[ -f "$BT_DIR/apksigner.bat" ]]; then
      APKSIGNER_BIN="$BT_DIR/apksigner.bat"
    fi
    if [[ -x "$BT_DIR/aapt2" ]]; then
      AAPT2_BIN="$BT_DIR/aapt2"
    elif [[ -f "$BT_DIR/aapt2.exe" ]]; then
      AAPT2_BIN="$BT_DIR/aapt2.exe"
    fi
  fi
fi

EXPECTED_CERT_SHA256=""
if [[ -n "$KEYSTORE_PATH_ARG" ]]; then
  if [[ ! -f "$KEYSTORE_PATH_ARG" ]]; then
    echo "RELEASE_SIGNING_NOT_CONFIGURED: Keystore not found at $KEYSTORE_PATH_ARG" >&2
    exit 1
  fi
  EFFECTIVE_STORE_PASS="${STORE_PASS:-${STORE_PASSWORD:-}}"
  if [[ -z "$EFFECTIVE_STORE_PASS" ]]; then
    echo "RELEASE_SIGNING_NOT_CONFIGURED: STORE_PASS (or STORE_PASSWORD) environment variable is required to validate keystore '$KEYSTORE_PATH_ARG'" >&2
    exit 1
  fi
  export EFFECTIVE_STORE_PASS

  # Validate keystore password & alias existence without echoing password
  if ! keytool -list -keystore "$KEYSTORE_PATH_ARG" -alias "$KEY_ALIAS_ARG" -storepass:env EFFECTIVE_STORE_PASS >/dev/null 2>&1; then
    echo "RELEASE_SIGNING_NOT_CONFIGURED: Invalid keystore password or missing alias '$KEY_ALIAS_ARG' in keystore $KEYSTORE_PATH_ARG" >&2
    exit 1
  fi

  EXPECTED_CERT_FILE="$TMP_CERT_DIR/expected.cer"
  if ! keytool -exportcert -keystore "$KEYSTORE_PATH_ARG" -alias "$KEY_ALIAS_ARG" -storepass:env EFFECTIVE_STORE_PASS -file "$EXPECTED_CERT_FILE" >/dev/null 2>&1; then
    echo "ERROR: Failed to export public certificate for alias '$KEY_ALIAS_ARG' from $KEYSTORE_PATH_ARG" >&2
    exit 1
  fi

  EXPECTED_CERT_SHA256="$(sha256sum "$EXPECTED_CERT_FILE" | awk '{print tolower($1)}')"
  if [[ ! "$EXPECTED_CERT_SHA256" =~ ^[0-9a-f]{64}$ ]]; then
    echo "ERROR: Could not compute valid SHA-256 fingerprint for exported keystore certificate" >&2
    exit 1
  fi
  echo "Expected keystore certificate SHA-256 ($KEY_ALIAS_ARG): $EXPECTED_CERT_SHA256"
fi

scan_archive_for_secrets() {
  local archive="$1"
  local entries
  entries="$(unzip -l "$archive" | awk '{print $4}')"
  if echo "$entries" | grep -qiE '\.(jks|keystore|pepk|pem|p12|pfx|env)$'; then
    echo "ERROR: Sensitive file extension packaged inside $archive" >&2
    exit 1
  fi
  if echo "$entries" | grep -qiE 'my-upload-key|service-account|firebase-adminsdk|google-services\.json|local\.properties|keystore\.properties'; then
    echo "ERROR: Credential file packaged inside $archive" >&2
    exit 1
  fi
}

: > "$CHECKSUMS_FILE"

if [[ -n "$APK_PATH" ]]; then
  if [[ ! -f "$APK_PATH" ]]; then
    echo "ERROR: APK not found at $APK_PATH" >&2
    exit 1
  fi
  if [[ -z "$APKSIGNER_BIN" ]]; then
    echo "ERROR: apksigner binary not found under $SDK_ROOT/build-tools" >&2
    exit 1
  fi

  if ! SIGN_INFO="$("$APKSIGNER_BIN" verify --verbose --print-certs "$APK_PATH" 2>&1)"; then
    echo "RELEASE_SIGNING_NOT_CONFIGURED: APK is unsigned or failed signature verification ($APK_PATH)" >&2
    echo "$SIGN_INFO" | head -n 20 >&2
    exit 1
  fi
  echo "$SIGN_INFO" | grep -E "Verifies|Verified using|(Signer #1|V[0-9]+ Signer:) certificate (DN|SHA-256)"
  if [[ "$ALLOW_DEBUG" != "true" ]] && echo "$SIGN_INFO" | grep -qi "CN=Android Debug"; then
    echo "RELEASE_CERTIFICATE_MISMATCH: Release APK appears to be signed with the Android Debug certificate!" >&2
    exit 1
  fi

  APK_CERT_SHA256="$(printf '%s\n' "$SIGN_INFO" | awk -F'certificate SHA-256 digest: ' '/certificate SHA-256 digest:/ {print tolower($2); exit}' | tr -d ':[:space:]')"
  if [[ ! "$APK_CERT_SHA256" =~ ^[0-9a-f]{64}$ ]]; then
    echo "ERROR: Failed to extract APK Signer #1 SHA-256 fingerprint from $APK_PATH" >&2
    exit 1
  fi

  if [[ -n "$EXPECTED_CERT_SHA256" && "$APK_CERT_SHA256" != "$EXPECTED_CERT_SHA256" ]]; then
    echo "RELEASE_CERTIFICATE_MISMATCH: APK signer certificate SHA-256 ($APK_CERT_SHA256) does NOT match expected keystore certificate ($EXPECTED_CERT_SHA256)!" >&2
    exit 1
  fi

  if [[ -n "$AAPT2_BIN" ]]; then
    ALL_BADGING="$("$AAPT2_BIN" dump badging "$APK_PATH")"
    BADGING="$(printf '%s\n' "$ALL_BADGING" | head -n 3)"
    echo "$BADGING"
    if ! echo "$BADGING" | grep -q "name='com.omega.nexora'"; then
      echo "ERROR: APK package name does not match com.omega.nexora" >&2
      exit 1
    fi
    if ! echo "$BADGING" | grep -qE "versionCode='[0-9]+'" || ! echo "$BADGING" | grep -qE "versionName='[^']+'"; then
      echo "ERROR: APK missing valid versionCode / versionName metadata" >&2
      exit 1
    fi
    if [[ "$ALLOW_DEBUG" != "true" ]] && echo "$ALL_BADGING" | grep -q "application-debuggable"; then
      echo "ERROR: Release APK must NOT have android:debuggable enabled!" >&2
      exit 1
    fi
  fi
  scan_archive_for_secrets "$APK_PATH"
  sha256sum "$APK_PATH" >> "$CHECKSUMS_FILE"
fi

if [[ -n "$AAB_PATH" ]]; then
  if [[ ! -f "$AAB_PATH" ]]; then
    echo "ERROR: AAB not found at $AAB_PATH" >&2
    exit 1
  fi
  AAB_VERIFY_OUT=""
  if ! AAB_VERIFY_OUT="$(jarsigner -verify -verbose "$AAB_PATH" 2>&1)"; then
    echo "ERROR: AAB signature verification failed for $AAB_PATH" >&2
    echo "$AAB_VERIFY_OUT" | head -n 20 >&2
    exit 1
  fi
  if printf '%s\n' "$AAB_VERIFY_OUT" | grep -qiE "jar is unsigned|unsigned entries which have not been integrity-checked"; then
    echo "RELEASE_SIGNING_NOT_CONFIGURED: AAB contains unsigned entries ($AAB_PATH)" >&2
    exit 1
  fi
  if ! printf '%s\n' "$AAB_VERIFY_OUT" | grep -q "jar verified\."; then
    echo "ERROR: AAB archive failed jarsigner verification for $AAB_PATH" >&2
    exit 1
  fi
  if printf '%s\n' "$AAB_VERIFY_OUT" | grep -qiE "invalid signature|SHA-.* digest error"; then
    echo "ERROR: AAB contains tampered entries: $AAB_PATH" >&2
    exit 1
  fi

  AAB_PRINTCERT="$(keytool -printcert -jarfile "$AAB_PATH")"
  if [[ "$ALLOW_DEBUG" != "true" ]] && echo "$AAB_PRINTCERT" | grep -qi "CN=Android Debug"; then
    echo "RELEASE_CERTIFICATE_MISMATCH: Release AAB appears to be signed with the Android Debug certificate!" >&2
    exit 1
  fi

  AAB_CERT_SHA256="$(printf '%s\n' "$AAB_PRINTCERT" | awk '/SHA256:/ {print tolower($2); exit}' | tr -d ':[:space:]')"
  if [[ ! "$AAB_CERT_SHA256" =~ ^[0-9a-f]{64}$ ]]; then
    echo "ERROR: Failed to extract AAB signer certificate SHA-256 fingerprint from $AAB_PATH" >&2
    exit 1
  fi
  echo "AAB signer certificate SHA-256: $AAB_CERT_SHA256"

  if [[ -n "$EXPECTED_CERT_SHA256" && "$AAB_CERT_SHA256" != "$EXPECTED_CERT_SHA256" ]]; then
    echo "RELEASE_CERTIFICATE_MISMATCH: AAB signer certificate SHA-256 ($AAB_CERT_SHA256) does NOT match expected keystore certificate ($EXPECTED_CERT_SHA256)!" >&2
    exit 1
  fi

  scan_archive_for_secrets "$AAB_PATH"
  sha256sum "$AAB_PATH" >> "$CHECKSUMS_FILE"
fi

if [[ -n "$MAPPING_PATH" ]]; then
  if [[ ! -s "$MAPPING_PATH" ]]; then
    echo "ERROR: R8 mapping file missing or empty at $MAPPING_PATH" >&2
    exit 1
  fi
  sha256sum "$MAPPING_PATH" >> "$CHECKSUMS_FILE"
fi

if [[ "$ALLOW_DEBUG" == "true" ]]; then
  echo "SIGNING_STATUS=DEBUG_SIGNING_VERIFIED"
else
  echo "RELEASE_SIGNING_STATUS=RELEASE_SIGNING_VERIFIED"
fi
echo "Signing verification completed cleanly."
