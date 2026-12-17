#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="."
REQUIRE_GIT="false"
SKIP_GIT="false"
GREP_BIN="${GREP_BIN:-grep}"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --root) ROOT_DIR="$2"; shift 2 ;;
    --require-git) REQUIRE_GIT="true"; shift ;;
    --skip-git) SKIP_GIT="true"; shift ;;
    *) echo "Unknown argument: $1" >&2; exit 2 ;;
  esac
done

MANIFEST_FILE="$ROOT_DIR/app/src/main/AndroidManifest.xml"
MAIN_DIR="$ROOT_DIR/app/src/main"
JAVA_DIR="$ROOT_DIR/app/src/main/java"
APP_PKG_DIR="$ROOT_DIR/app/src/main/java/com/omega/nexora"
SMS_REF_CHECKER="$SCRIPT_DIR/lib/check-executable-sms-refs.mjs"

for req_path in "$MANIFEST_FILE" "$MAIN_DIR" "$JAVA_DIR" "$APP_PKG_DIR"; do
  if [[ ! -e "$req_path" ]]; then
    echo "ERROR: Required security gate path missing: $req_path" >&2
    exit 2
  fi
done

if [[ ! -f "$SMS_REF_CHECKER" ]]; then
  echo "ERROR: Missing raw SMS checker helper: $SMS_REF_CHECKER" >&2
  exit 2
fi

run_grep_fail_on_match() {
  local label="$1"
  local pattern="$2"
  local redact_values="$3"
  shift 3

  local out_file err_file rc
  out_file="$(mktemp)"
  err_file="$(mktemp)"
  rc=0
  "$GREP_BIN" -rnE --binary-files=without-match \
    --exclude='*.png' --exclude='*.webp' --exclude='*.jpg' --exclude='*.jpeg' \
    --exclude='*.jar' --exclude='*.keystore' --exclude='*.jks' --exclude='*.pepk' \
    --exclude='*.p12' --exclude='*.pfx' --exclude='*.so' --exclude='*.dex' \
    -e "$pattern" "$@" >"$out_file" 2>"$err_file" || rc=$?

  if [[ "$rc" -ge 2 ]]; then
    echo "ERROR: grep execution failed during '$label' (exit $rc)" >&2
    if [[ -s "$err_file" ]]; then
      cat "$err_file" >&2
    fi
    rm -f "$out_file" "$err_file"
    exit "$rc"
  fi

  if [[ "$rc" -eq 0 ]]; then
    echo "ERROR: Security gate failed — $label" >&2
    if [[ "$redact_values" == "true" ]]; then
      cut -d: -f1,2 "$out_file" | head -n 20 >&2
    else
      head -n 20 "$out_file" >&2
    fi
    rm -f "$out_file" "$err_file"
    exit 1
  fi

  rm -f "$out_file" "$err_file"
}

run_grep_require_match() {
  local label="$1"
  local pattern="$2"
  local target_file="$3"

  local err_file rc
  err_file="$(mktemp)"
  rc=0
  "$GREP_BIN" -qE -e "$pattern" "$target_file" 2>"$err_file" || rc=$?

  if [[ "$rc" -ge 2 ]]; then
    echo "ERROR: grep execution failed during '$label' (exit $rc)" >&2
    [[ -s "$err_file" ]] && cat "$err_file" >&2
    rm -f "$err_file"
    exit "$rc"
  fi
  if [[ "$rc" -ne 0 ]]; then
    echo "ERROR: Security gate failed — $label (missing required pattern in $target_file)" >&2
    rm -f "$err_file"
    exit 1
  fi
  rm -f "$err_file"
}

# 1. Manifest Permissions Allowlist & Hardening Gate
# Permits ONLY the explicitly justified SMS-reader, Dual-SIM, network, and keep-alive permissions.
ALLOWED_PERMS_REGEX='^(android\.permission\.(INTERNET|ACCESS_NETWORK_STATE|RECEIVE_SMS|READ_SMS|READ_PHONE_STATE|POST_NOTIFICATIONS|REQUEST_IGNORE_BATTERY_OPTIMIZATIONS|FOREGROUND_SERVICE|FOREGROUND_SERVICE_SPECIAL_USE|RECEIVE_BOOT_COMPLETED|BROADCAST_SMS))$'

declared_perms_out="$(mktemp)"
perm_err="$(mktemp)"
perm_rc=0
"$GREP_BIN" -oE 'android\.permission\.[A-Z0-9_]+' "$MANIFEST_FILE" >"$declared_perms_out" 2>"$perm_err" || perm_rc=$?
if [[ "$perm_rc" -ge 2 ]]; then
  echo "ERROR: grep execution failed during 'AndroidManifest permission extraction' (exit $perm_rc)" >&2
  [[ -s "$perm_err" ]] && cat "$perm_err" >&2
  rm -f "$declared_perms_out" "$perm_err"
  exit "$perm_rc"
fi
if [[ "$perm_rc" -eq 0 ]]; then
  while IFS= read -r perm; do
    if [[ ! "$perm" =~ $ALLOWED_PERMS_REGEX ]]; then
      echo "ERROR: Security gate failed — Prohibited or unjustified Android permission in AndroidManifest.xml: $perm" >&2
      rm -f "$declared_perms_out" "$perm_err"
      exit 1
    fi
  done < <(sort -u "$declared_perms_out")
fi
rm -f "$declared_perms_out" "$perm_err"

# Verify SMS permissions are confined to documented intake & settings UI classes, never network/upload layers
for forbidden_sms_perm_file in "$APP_PKG_DIR/Api.java" "$APP_PKG_DIR/Sync.java" "$APP_PKG_DIR/Store.java" "$APP_PKG_DIR/Projects.java" "$APP_PKG_DIR/Project.java" "$APP_PKG_DIR/PaymentPayload.java"; do
  if [[ -f "$forbidden_sms_perm_file" ]]; then
    run_grep_fail_on_match \
      "SMS permission API referenced outside documented intake/UI classes" \
      'READ_SMS|RECEIVE_SMS|content://sms' \
      "false" \
      "$forbidden_sms_perm_file"
  fi
done

run_grep_require_match \
  "android:allowBackup=\"false\" required" \
  'android:allowBackup="false"' \
  "$MANIFEST_FILE"

run_grep_require_match \
  "android:usesCleartextTraffic=\"false\" required" \
  'android:usesCleartextTraffic="false"' \
  "$MANIFEST_FILE"

# 2. Embedded API Keys, Private Keys, Service Credentials & Firebase Admin SDK Gate
SECRET_SCAN_TARGETS=("$MAIN_DIR")
for opt_target in \
  "$ROOT_DIR/firebase" \
  "$ROOT_DIR/supabase" \
  "$ROOT_DIR/.github" \
  "$ROOT_DIR/public" \
  "$ROOT_DIR/.env.example"; do
  if [[ -e "$opt_target" ]]; then
    SECRET_SCAN_TARGETS+=("$opt_target")
  fi
done

run_grep_fail_on_match \
  "Embedded secret, token, private key, or service credential in project source/config" \
  '-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----|AIza[0-9A-Za-z_-]{20,}|eyJ[A-Za-z0-9_-]{20,}\.[A-Za-z0-9_-]{20,}|sb_secret_[0-9A-Za-z_-]{12,}|sbp_[0-9A-Za-z_-]{12,}|firebase-adminsdk|SUPABASE_SERVICE_ROLE|service_role["'\'']?\s*[:=]\s*["'\'']?[A-Za-z0-9._-]{12,}|postgres(ql)?://[^[:space:]]+' \
  "true" \
  "${SECRET_SCAN_TARGETS[@]}"

run_grep_fail_on_match \
  "Forbidden service_role reference in Android Java sources" \
  '\bservice_role\b' \
  "true" \
  "$JAVA_DIR"

# 3. Unredacted Logging Gate
run_grep_fail_on_match \
  "Unredacted Log.* / printStackTrace / System.out|err call in app/src/main/java/" \
  '\bLog\.(v|d|i|w|e|wtf)\(|printStackTrace\(|System\.(out|err)\.print' \
  "false" \
  "$JAVA_DIR"

# 4. Raw SMS Body Reference Gate on Network/Payload/Sync Sources (Comment-Aware)
OUTBOUND_SCAN_FILES=()
for rel in Api.java Sync.java PaymentPayload.java BackendAuthorization.java; do
  if [[ -f "$APP_PKG_DIR/$rel" ]]; then
    OUTBOUND_SCAN_FILES+=("$APP_PKG_DIR/$rel")
  fi
done
if [[ "${#OUTBOUND_SCAN_FILES[@]}" -eq 0 ]]; then
  echo "ERROR: Required Java network/sync files missing under $APP_PKG_DIR" >&2
  exit 2
fi
node "$SMS_REF_CHECKER" "${OUTBOUND_SCAN_FILES[@]}"

# 5. Plaintext SMS / Credential Persistence, Cross-Project Side Effects & Ownership Fail-Closed Checks
if [[ -f "$APP_PKG_DIR/Project.java" ]]; then
  run_grep_fail_on_match \
    "Plaintext credential serialization in Project.java" \
    '\.put\("dbUrl"|\.put\("key"' \
    "false" \
    "$APP_PKG_DIR/Project.java"

  run_grep_fail_on_match \
    "Unknown SIM attribution bypass in Project.java" \
    'slot\s*!=\s*0\s*&&\s*smsSlot\s*!=\s*0' \
    "false" \
    "$APP_PKG_DIR/Project.java"
fi

if [[ -f "$APP_PKG_DIR/Projects.java" ]]; then
  run_grep_fail_on_match \
    "Plaintext SharedPreferences project credential write in Projects.java" \
    'putString\(LEGACY_PREF_KEY|putString\("projects"' \
    "false" \
    "$APP_PKG_DIR/Projects.java"
fi

if [[ -f "$APP_PKG_DIR/Sync.java" ]]; then
  run_grep_fail_on_match \
    "Cross-project write or usedBy propagation in Sync.java" \
    'crossBlock\(|"other-project"|sms_inbox/' \
    "false" \
    "$APP_PKG_DIR/Sync.java"

  run_grep_require_match \
    "BackendAuthorization fail-closed gate required in Sync.java" \
    'BackendAuthorization' \
    "$APP_PKG_DIR/Sync.java"

  run_grep_require_match \
    "ProjectRouter single-owner routing required in Sync.java" \
    'ProjectRouter\.route' \
    "$APP_PKG_DIR/Sync.java"
fi

if [[ -f "$APP_PKG_DIR/Store.java" ]]; then
  run_grep_require_match \
    "AndroidKeyStore AES-GCM encryption required in Store.java" \
    'AndroidKeyStoreCipher|CryptoEngine' \
    "$APP_PKG_DIR/Store.java"

  run_grep_fail_on_match \
    "Plaintext sms_store.json write regression in Store.java" \
    'FileOutputStream\((tmp|dst|legacy)\).*sms_store\.json|new FileOutputStream\(new File\([^,]+,\s*"sms_store\.json"' \
    "false" \
    "$APP_PKG_DIR/Store.java"
fi

# 6. Tracked Secrets, Keystores, Reference/, and Container Scratch Exclusion Gate
if [[ "$SKIP_GIT" != "true" ]] && { [[ -d "$ROOT_DIR/.git" ]] || [[ "$REQUIRE_GIT" == "true" ]]; }; then
  if [[ ! -d "$ROOT_DIR/.git" ]]; then
    echo "ERROR: --require-git requested but $ROOT_DIR/.git is absent" >&2
    exit 2
  fi
  tracked_violations=()
  while IFS= read -r -d '' tracked_path; do
    case "$tracked_path" in
      .env.example|.env.template)
        ;;
      .env|.env.*|*/.env|*/.env.*|local.properties|*/local.properties)
        tracked_violations+=("$tracked_path")
        ;;
      Reference|Reference/*|*/Reference|*/Reference/*|NexOra-Database-key-Gen|NexOra-Database-key-Gen/*|*/NexOra-Database-key-Gen|*/NexOra-Database-key-Gen/*)
        tracked_violations+=("$tracked_path")
        ;;
      public/assets/aistudio|public/assets/aistudio/*|workspace|workspace/*)
        tracked_violations+=("$tracked_path")
        ;;
      *.jks|*.keystore|*.ks|*.pepk|*.p12|*.pfx|*.pem|*.key)
        tracked_violations+=("$tracked_path")
        ;;
      google-services.json|*/google-services.json|*service-account*.json|*firebase-adminsdk*.json|*credentials*.json|release-checksums.sha256|database-debug.log)
        tracked_violations+=("$tracked_path")
        ;;
    esac
  done < <(git -C "$ROOT_DIR" ls-files -z)

  if [[ "${#tracked_violations[@]}" -gt 0 ]]; then
    echo "ERROR: Forbidden secret, keystore, Reference/, or scratch artifact tracked in Git:" >&2
    printf '  %s\n' "${tracked_violations[@]}" >&2
    exit 1
  fi

  PUBLIC_FILTER_HELPER="$SCRIPT_DIR/filter-public-assets.mjs"
  if [[ ! -f "$PUBLIC_FILTER_HELPER" ]]; then
    echo "ERROR: Missing public/ filter helper: $PUBLIC_FILTER_HELPER" >&2
    exit 2
  fi
  if ! git -C "$ROOT_DIR" ls-files -z | node "$PUBLIC_FILTER_HELPER" --paths-from-nul-stdin --fail-on-blocked; then
    exit 1
  fi
fi

# 7. Untracked Secret / Keystore / Reference Workspace Check (outside build/.gradle)
forbidden_fs="$(find "$ROOT_DIR" \
  \( -path "$ROOT_DIR/.git" -o -path "$ROOT_DIR/.gradle" -o -path "*/build" \) -prune \
  -o \( \
    -name "local.properties" -o -name "my-upload-key.jks" -o -name "*.pepk" \
    -o -name "google-services.json" -o -name "*service-account*.json" -o -name "*firebase-adminsdk*.json" \
    -o -name "*credentials*.json" -o -name "Reference" -o -name "NexOra-Database-key-Gen" \
  \) -print)"

if [[ -z "$forbidden_fs" && -f "$ROOT_DIR/.env" ]]; then
  if [[ -n "$(tr -d '[:space:]' < "$ROOT_DIR/.env")" ]]; then
    forbidden_fs="$ROOT_DIR/.env"
  fi
fi

if [[ -n "$forbidden_fs" ]]; then
  echo "ERROR: Forbidden secret, keystore, or read-only reference artifact present in workspace:" >&2
  echo "$forbidden_fs" >&2
  exit 1
fi

echo "SECURITY GATE PASSED: Java source, manifest allowlist, secrets, logging, encryption, isolation, and raw SMS privacy checks clean."
