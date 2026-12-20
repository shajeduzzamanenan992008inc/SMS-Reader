# Legacy Reference Audit

Search date: 2026-12-17

## Case-Sensitive Search Commands

```bash
grep -rnE "com\.ishan|SMS READER|SMSREADER|LegacySmsReader|ishan_sms|Ishan|NEX-ORA|OMEGA NEXORA" \
  --exclude-dir=.git --exclude-dir=.gradle --exclude-dir=build --exclude-dir=.freebuff --exclude-dir=docs .
```

Result: one match only.

| File | Line | Match | Reason kept |
| --- | --- | --- | --- |
| `app/src/test/java/com/omega/nexora/IdentityMigrationTest.java` | 77 | `decrypt("com.ishan.sms", salt, iv, ct)` | Negative regression check proving the new encrypted credit does NOT decrypt under the old legacy package name. Not a product reference. |

## Other Historical References Reviewed

- `scripts/test-verify-release-signing.mjs` contains the string `package="com.omega.nexora"` — official, kept.
- `scripts/filter-public-assets.mjs` allows `public/NexOra-SMS-Reader-icon/` — official, kept.
- `scripts/security-gate.sh` checks `com.omega.nexora` APK badging — official, kept.

## Stale Metadata Mismatches (Documented, Not Weakened)

These files belong to a larger Kotlin/Jetpack Compose project that is not in this tree. Their policy/functional expectations do not match the canonical Java app:

1. `scripts/security-gate.sh`
   - Requires `app/src/main/java/com/omega/nexora/core/network` and `.../domain/sync`; these directories do not exist. Current run exits with code 2: `ERROR: Required security gate path missing: ./app/src/main/java/com/omega/nexora/core/network`.
   - Its manifest policy forbids `READ_SMS` and `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`; the canonical app intentionally declares both for its SMS-inbox safety net and keep-alive flow.
   - Its raw-SMS network scan targets the missing `core/network` and `domain/sync` paths.
   - It was not relaxed, because doing so would change the project's security policy.
2. `scripts/test-security-gate.mjs` — fails because it tests the stale gate layout/policy. Exit status 1.
3. `scripts/test-verify-release-signing.mjs` — on Windows fails because it spawns `android-sdk/build-tools/36.1.0/apksigner` without the `.bat` extension (`ENOENT`). With `ANDROID_SDK_ROOT` set it reaches that spawn and fails there. On Linux CI the original script can run.
4. `.github/workflows/android-ci.yml` and `android-release.yml`
   - Task names were changed from `:app:compileReleaseKotlin` / `:app:lintVitalRelease` to the Java task `:app:compileReleaseJavaWithJavac` and R8 `:app:minifyReleaseWithR8` (the project disables `lintVitalRelease` via `lint.checkReleaseBuilds = false`).
   - The workflows still call the stale security gate, Firebase/Supabase scripts and signing steps. The release workflow expects a `signingConfigs.release` that does not exist in `app/build.gradle`; signing configuration was not invented or modified.
5. Supabase/Firebase scripts:
   - `node scripts/validate-supabase-migrations.mjs` passed (exit 0).
   - `node scripts/validate-firebase-rules.mjs` passed (exit 0).
   - Their identity comments were updated `OMEGA NEXORA` → `NexOra`; SQL/rule contracts were not changed.

## Remaining Legacy References Summary

No legacy product, package, company or UI identity string remains in the canonical app source, resources, manifest, Gradle files or README. The single intentional package reference in the unit test is the only legacy string outside historical migration reports.
