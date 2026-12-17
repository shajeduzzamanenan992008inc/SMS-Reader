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
NET_DIR="$ROOT_DIR/app/src/main/java/com/omega/nexora/core/network"
SYNC_DIR="$ROOT_DIR/app/src/main/java/com/omega/nexora/domain/sync"
SMS_REF_CHECKER="$SCRIPT_DIR/lib/check-executable-sms-refs.mjs"

for req_path in "$MANIFEST_FILE" "$MAIN_DIR" "$JAVA_DIR" "$NET_DIR" "$SYNC_DIR"; do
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
      # Never echo secret material into CI logs; print file:line only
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
    echo "ERROR: Security gate failed — $label (missing required hardening attribute in $target_file)" >&2
    rm -f "$err_file"
    exit 1
  fi
  rm -f "$err_file"
}

# 1. Play Policy & Manifest Permissions Gate
run_grep_fail_on_match \
  "Prohibited Android permission declared in AndroidManifest.xml" \
  "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS|READ_SMS|SEND_SMS|READ_EXTERNAL_STORAGE|READ_MEDIA_IMAGES|READ_MEDIA_VIDEO|WRITE_EXTERNAL_STORAGE" \
  "false" \
  "$MANIFEST_FILE"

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
  "Embedded secret, token, private key, or Firebase Admin SDK credential in project source/config" \
  '-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----|AIza[0-9A-Za-z_-]{20,}|eyJ[A-Za-z0-9_-]{20,}\.[A-Za-z0-9_-]{20,}|sb_secret_[0-9A-Za-z_-]{12,}|sbp_[0-9A-Za-z_-]{12,}|firebase-adminsdk' \
  "true" \
  "${SECRET_SCAN_TARGETS[@]}"

# 3. Unredacted Logging Gate
run_grep_fail_on_match \
  "Unredacted Log.* / printStackTrace / System.out|err call in app/src/main/java/" \
  '\bLog\.(v|d|i|w|e|wtf)\(|printStackTrace\(|System\.(out|err)\.print' \
  "false" \
  "$JAVA_DIR"

# 4. Raw SMS Body Reference Gate (Fixed Phase 6.6.2: no inverted pipe, handles grep 0/1/2+, strips only real comments)
raw_out="$(mktemp)"
raw_err="$(mktemp)"
raw_rc=0
"$GREP_BIN" -rnE --binary-files=without-match --include='*.kt' --include='*.kts' --include='*.java' \
  'sms\.body|putIfMapped\([^)]*smsBody|mapping\.smsBody|safeMapping\.smsBody|sms_body|raw_body|put\("smsBody"' \
  "$NET_DIR" "$SYNC_DIR" >"$raw_out" 2>"$raw_err" || raw_rc=$?

if [[ "$raw_rc" -ge 2 ]]; then
  echo "ERROR: grep execution failed during raw SMS reference scan (exit $raw_rc)" >&2
  [[ -s "$raw_err" ]] && cat "$raw_err" >&2
  rm -f "$raw_out" "$raw_err"
  exit "$raw_rc"
fi

if [[ "$raw_rc" -eq 0 ]]; then
  mapfile -t candidate_files < <(cut -d: -f1 "$raw_out" | sort -u)
  rm -f "$raw_out" "$raw_err"
  node "$SMS_REF_CHECKER" "${candidate_files[@]}"
else
  rm -f "$raw_out" "$raw_err"
fi

# Always run full multiline comment-aware AST/lexical scan across all network/sync sources as defense in depth
node "$SMS_REF_CHECKER" --scan-dirs "$NET_DIR" "$SYNC_DIR"

# 5. Tracked Secrets, Keystores, Reference/, and Container Scratch Exclusion Gate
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

# 6. Untracked Secret / Keystore / Reference Workspace Check (outside build/.gradle)
forbidden_fs="$(find "$ROOT_DIR" \
  \( -path "$ROOT_DIR/.git" -o -path "$ROOT_DIR/.gradle" -o -path "*/build" \) -prune \
  -o \( \
    -name ".env" -o -name "local.properties" -o -name "my-upload-key.jks" -o -name "*.pepk" \
    -o -name "google-services.json" -o -name "*service-account*.json" -o -name "*firebase-adminsdk*.json" \
    -o -name "*credentials*.json" -o -name "Reference" -o -name "NexOra-Database-key-Gen" \
  \) -print)"

if [[ -n "$forbidden_fs" ]]; then
  echo "ERROR: Forbidden secret, keystore, or read-only reference artifact present in workspace:" >&2
  echo "$forbidden_fs" >&2
  exit 1
fi

echo "SECURITY GATE PASSED: Manifest, secrets, logging, raw SMS privacy, and repository hygiene checks clean."
