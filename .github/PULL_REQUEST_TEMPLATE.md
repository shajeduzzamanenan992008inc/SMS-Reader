## Summary

Describe what changed and why.

## Scope

- [ ] Bug fix
- [ ] Feature
- [ ] Refactor
- [ ] Security / privacy
- [ ] Localization (30 languages)
- [ ] Database / Firebase rules / migrations
- [ ] Documentation
- [ ] Infrastructure / CI/CD

## Verification

List the exact commands, environments, and results. Do not claim checks that were not run.

- [ ] `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`
- [ ] `./gradlew :app:compileReleaseJavaWithJavac :app:minifyReleaseWithR8`
- [ ] `./scripts/security-gate.sh --require-git` and `node --test scripts/test-security-gate.mjs`
- [ ] `node scripts/validate-localization.mjs`
- [ ] `node scripts/validate-firebase-rules.mjs` / `node scripts/validate-supabase-migrations.mjs` (when relevant)
- [ ] Physical device / dual-SIM / live backend verification (when relevant)

## NexOra Security & Privacy Checklist

- [ ] Strict `PAYMENT_ONLY` scope preserved (OTP, PIN, auth, promo, and personal SMS remain rejected)
- [ ] No raw SMS `body` logged, stored in outbound payloads, or exposed in errors
- [ ] No plaintext secrets, keystores, passwords, JWTs, or `Reader Key` values added to code/logs/prefs
- [ ] Original Android SMS Inbox is never modified or deleted
- [ ] `dialog_project.xml` remains 3 inputs (`etPName`, `etPUrl`, `etPKey`, 0 spinners) unless explicitly approved

## Risk and Rollout

Describe compatibility, Room/Supabase migrations, operational impact, rollback/forward-recovery, and any required owner actions.

## Evidence

Add redacted logs, test summaries, or screenshots where relevant.
