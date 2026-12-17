#!/usr/bin/env bash
set -euo pipefail

# NexOra — Firebase RTDB Static & Live Emulator CI Verification Harness (Phase 6.9)
#
# Executes both static rules/bootstrap validation and the genuine Firebase Realtime Database Emulator
# against `firebase/database.rules.json` on isolated demo project `demo-nexora`.
# Captures sanitized logs, assertion summary, and exit diagnostics inside `app/build/reports/firebase/`.
# Never masks failures and never deploys or touches production Firebase projects.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
REPORT_DIR="$REPO_ROOT/app/build/reports/firebase"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --report-dir)
      if [[ "$2" = /* ]]; then
        REPORT_DIR="$2"
      else
        REPORT_DIR="$REPO_ROOT/$2"
      fi
      shift 2
      ;;
    *)
      echo "Unknown argument: $1" >&2
      exit 2
      ;;
  esac
done

mkdir -p "$REPORT_DIR"

RULES_LOG="$REPORT_DIR/rules-validation.log"
EMU_TEST_LOG="$REPORT_DIR/emulator-test.log"
EMU_STARTUP_LOG="$REPORT_DIR/emulator-startup.log"
ASSERTION_SUMMARY="$REPORT_DIR/assertion-summary.txt"
EXIT_SUMMARY="$REPORT_DIR/exit-code-summary.txt"

sanitize_stream() {
  sed -E \
    -e 's/eyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]*\.[A-Za-z0-9_-]*/[REDACTED_JWT]/g' \
    -e 's/(access_token|auth|apiKey|private_key)=([^&[:space:]]+)/\1=[REDACTED]/g' \
    -e 's/-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----/[REDACTED_PEM_HEADER]/g'
}

cd "$REPO_ROOT"

FIREBASE_VERSION="missing"
if command -v firebase >/dev/null 2>&1; then
  FIREBASE_VERSION="$(firebase --version 2>/dev/null | head -n 1 || echo "unknown")"
fi

if ! command -v firebase >/dev/null 2>&1; then
  echo "BLOCKED: 'firebase' CLI is not installed in PATH." | tee "$RULES_LOG" >&2
  cat > "$EXIT_SUMMARY" <<EOF
STAGE=PREFLIGHT
FIREBASE_CLI_VERSION=$FIREBASE_VERSION
RULES_VALIDATION_EXIT=NOT_RUN
EMULATOR_EXEC_EXIT=2
FINAL_EXIT=2
FAILURE_CATEGORY=EMULATOR_STARTUP_FAILURE
EOF
  exit 2
fi

RULES_EXIT=0
set +e
node scripts/validate-firebase-rules.mjs 2>&1 | sanitize_stream | tee "$RULES_LOG"
RULES_EXIT="${PIPESTATUS[0]}"
set -e

if [[ "$RULES_EXIT" -ne 0 ]]; then
  cat > "$EXIT_SUMMARY" <<EOF
STAGE=STATIC_RULES_VALIDATION
FIREBASE_CLI_VERSION=$FIREBASE_VERSION
DEMO_PROJECT=demo-nexora
NAMESPACE=demo-nexora-default-rtdb
RULES_VALIDATION_EXIT=$RULES_EXIT
EMULATOR_EXEC_EXIT=NOT_RUN
FINAL_EXIT=$RULES_EXIT
FAILURE_CATEGORY=RULES_COMPILATION_OR_STATIC_VALIDATION_FAILURE
EOF
  exit "$RULES_EXIT"
fi

rm -f "$REPO_ROOT/database-debug.log" "$REPO_ROOT/firebase-debug.log"

EMU_EXIT=0
set +e
firebase emulators:exec \
  --only database \
  --config firebase/firebase.json \
  --project demo-nexora \
  "node scripts/test-firebase-emulator.mjs" 2>&1 | sanitize_stream | tee "$EMU_TEST_LOG"
EMU_EXIT="${PIPESTATUS[0]}"
set -e

# Always collect and sanitize emulator startup/shutdown log, then clean root debug logs
: > "$EMU_STARTUP_LOG"
for dbg_log in "$REPO_ROOT/database-debug.log" "$REPO_ROOT/firebase-debug.log"; do
  if [[ -f "$dbg_log" ]]; then
    sanitize_stream < "$dbg_log" >> "$EMU_STARTUP_LOG"
    rm -f "$dbg_log"
  fi
done

SHUTDOWN_ERROR="false"
if grep -qiE "Error stopping|Failed to stop|Shutdown.*failed" "$EMU_TEST_LOG" "$EMU_STARTUP_LOG"; then
  SHUTDOWN_ERROR="true"
fi

FAILURE_CATEGORY="NONE"
FINAL_EXIT="$EMU_EXIT"

if [[ "$EMU_EXIT" -ne 0 ]]; then
  if grep -qiE "Error parsing rules|Invalid rules|Parse error|failed to load database rules" "$EMU_TEST_LOG" "$EMU_STARTUP_LOG"; then
    FAILURE_CATEGORY="RULES_COMPILATION_FAILURE"
  elif [[ "$EMU_EXIT" -eq 12 ]] || grep -q "DIAGNOSTIC_STAGE=AUTHENTICATION_FIXTURE_FAILURE" "$EMU_TEST_LOG"; then
    FAILURE_CATEGORY="AUTHENTICATION_FIXTURE_FAILURE"
  elif [[ "$EMU_EXIT" -eq 11 ]] || grep -qiE "Could not start|ECONNREFUSED|EADDRINUSE|Unable to download.*emulator|DIAGNOSTIC_STAGE=EMULATOR_STARTUP_OR_CONNECTIVITY_FAILURE" "$EMU_TEST_LOG" "$EMU_STARTUP_LOG"; then
    FAILURE_CATEGORY="EMULATOR_STARTUP_FAILURE"
  elif grep -qE "DIAGNOSTIC_STAGE=AUTHORIZATION_ASSERTION_FAILURE|AssertionError" "$EMU_TEST_LOG"; then
    FAILURE_CATEGORY="AUTHORIZATION_ASSERTION_FAILURE"
  elif [[ "$SHUTDOWN_ERROR" == "true" ]]; then
    FAILURE_CATEGORY="EMULATOR_SHUTDOWN_FAILURE"
  else
    FAILURE_CATEGORY="EMULATOR_EXECUTION_FAILURE"
  fi
elif [[ "$SHUTDOWN_ERROR" == "true" ]]; then
  FAILURE_CATEGORY="EMULATOR_SHUTDOWN_FAILURE"
  FINAL_EXIT=14
fi

ASSERTION_LINE="$(grep -E "ALL LIVE FIREBASE RTDB EMULATOR RULES TESTS PASSED" "$EMU_TEST_LOG" | tail -n 1 || true)"
if [[ -z "$ASSERTION_LINE" ]]; then
  ASSERTION_LINE="FAILED_OR_INCOMPLETE (see emulator-test.log)"
fi

cat > "$ASSERTION_SUMMARY" <<EOF
FIREBASE_CLI_VERSION=$FIREBASE_VERSION
DEMO_PROJECT=demo-nexora
NAMESPACE=demo-nexora-default-rtdb
RULES_FILE=firebase/database.rules.json
STATIC_VALIDATOR_OUTPUT=$(tail -n 1 "$RULES_LOG" || true)
EMULATOR_RESULT=$ASSERTION_LINE
FAILURE_CATEGORY=$FAILURE_CATEGORY
EOF

cat > "$EXIT_SUMMARY" <<EOF
STAGE=FIREBASE_RTDB_EMULATOR_CI
FIREBASE_CLI_VERSION=$FIREBASE_VERSION
DEMO_PROJECT=demo-nexora
NAMESPACE=demo-nexora-default-rtdb
RULES_VALIDATION_EXIT=$RULES_EXIT
EMULATOR_EXEC_EXIT=$EMU_EXIT
FINAL_EXIT=$FINAL_EXIT
FAILURE_CATEGORY=$FAILURE_CATEGORY
EOF

exit "$FINAL_EXIT"
