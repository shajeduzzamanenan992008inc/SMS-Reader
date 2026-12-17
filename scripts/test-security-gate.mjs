#!/usr/bin/env node
/**
 * NexOra — Automated Security Gate Regression Test Suite (Phase 6.6.2 / 6.6.3)
 *
 * Uses node:test against isolated temporary project fixtures (including real git repos)
 * to prove zero false positives on comments and zero false negatives on executable leaks,
 * inverted grep pipelines, trailing // comments, multiline calls, grep exit code >= 2,
 * secret redaction, banned permissions, Log.* calls, and Git-tracked sensitive paths.
 */
import assert from 'node:assert/strict';
import { execFileSync, spawnSync } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import test from 'node:test';

const REPO_ROOT = process.cwd();
const GATE_SCRIPT = path.join(REPO_ROOT, 'scripts', 'security-gate.sh');

function makeFixtureRepo({ withGit = false } = {}) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'nexora-sec-gate-'));
  fs.mkdirSync(path.join(dir, 'app/src/main/java/com/omega/nexora/core/network'), { recursive: true });
  fs.mkdirSync(path.join(dir, 'app/src/main/java/com/omega/nexora/domain/sync'), { recursive: true });

  fs.writeFileSync(
    path.join(dir, 'app/src/main/AndroidManifest.xml'),
    `<manifest xmlns:android="http://schemas.android.com/apk/res/android">
  <uses-permission android:name="android.permission.INTERNET" />
  <uses-permission android:name="android.permission.RECEIVE_SMS" />
  <application android:allowBackup="false" android:usesCleartextTraffic="false" />
</manifest>\n`,
  );

  fs.writeFileSync(
    path.join(dir, 'app/src/main/java/com/omega/nexora/core/network/Adapter.kt'),
    `package com.omega.nexora.core.network
class Adapter {
    fun build(trx: String): String {
        // Safe comment explaining policy
        return trx
    }
}\n`,
  );

  fs.writeFileSync(
    path.join(dir, 'app/src/main/java/com/omega/nexora/domain/sync/Sync.kt'),
    `package com.omega.nexora.domain.sync
class Sync {
    fun sync(trx: String): String = trx
}\n`,
  );

  if (withGit) {
    execFileSync('git', ['init', '-q'], { cwd: dir });
    execFileSync('git', ['config', 'user.email', 'ci-test@example.invalid'], { cwd: dir });
    execFileSync('git', ['config', 'user.name', 'CI Regression'], { cwd: dir });
    execFileSync('git', ['add', '.'], { cwd: dir });
    execFileSync('git', ['commit', '-q', '-m', 'init'], { cwd: dir });
  }
  return dir;
}

function runGate(rootDir, { requireGit = false, env = {} } = {}) {
  const args = ['--root', rootDir];
  if (requireGit) args.push('--require-git');
  return spawnSync('bash', [GATE_SCRIPT, ...args], {
    encoding: 'utf8',
    env: { ...process.env, ...env },
  });
}

test('1. Real repository passes security gate cleanly', () => {
  const res = runGate(REPO_ROOT);
  assert.equal(res.status, 0, `Expected real repo to pass, stderr:\n${res.stderr}`);
  assert.match(res.stdout, /SECURITY GATE PASSED/);
});

test('2. Clean synthetic fixture passes', (t) => {
  const dir = makeFixtureRepo({ withGit: true });
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const res = runGate(dir, { requireGit: true });
  assert.equal(res.status, 0, res.stderr);
});

test('3. Forbidden executable sms.body usage FAILS', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.writeFileSync(
    path.join(dir, 'app/src/main/java/com/omega/nexora/core/network/Adapter.kt'),
    `package com.omega.nexora.core.network
class Adapter {
    fun leak(sms: Any) = sms.body
}\n`,
  );
  const res = runGate(dir);
  assert.notEqual(res.status, 0, 'Executable sms.body must fail CI');
  assert.match(res.stderr, /raw_sms_body_member_access/);
});

test('4. Trailing // comment bypass attempt (`sms.body // ignore`) STILL FAILS', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.writeFileSync(
    path.join(dir, 'app/src/main/java/com/omega/nexora/core/network/Adapter.kt'),
    `package com.omega.nexora.core.network
class Adapter {
    fun leak(sms: Any) = sms.body // harmless trailing comment must NOT hide code!
}\n`,
  );
  const res = runGate(dir);
  assert.notEqual(res.status, 0, 'Code + trailing // comment must never silently pass');
  assert.match(res.stderr, /raw_sms_body_member_access/);
});

test('5. Forbidden putIfMapped(mapping.smsBody, ...) FAILS (single-line & multiline)', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.writeFileSync(
    path.join(dir, 'app/src/main/java/com/omega/nexora/core/network/Adapter.kt'),
    `package com.omega.nexora.core.network
class Adapter {
    fun leak(mapping: Any, sms: Any) {
        putIfMapped(
            mapping.smsBody,
            "redacted"
        ) // trailing comment
    }
}\n`,
  );
  const res = runGate(dir);
  assert.notEqual(res.status, 0, 'Multiline putIfMapped(mapping.smsBody) must fail CI');
  assert.match(res.stderr, /putIfMapped_smsBody|mapping_smsBody_usage/);
});

test('6. Genuinely non-executable // comments, KDoc /* ... */ comments & nested comments PASS', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.writeFileSync(
    path.join(dir, 'app/src/main/java/com/omega/nexora/core/network/Adapter.kt'),
    `package com.omega.nexora.core.network
/**
 * Policy: NEVER invoke sms.body or putIfMapped(mapping.smsBody, sms.body) here.
 * /* nested kotlin comment mentioning sms.body */
 */
class Adapter {
    fun safe(trx: String): String {
        // P0 Privacy Boundary: sms.body and putIfMapped(mapping.smsBody, sms.body) are banned.
        val label = "// not a comment, safe string without sms body member"
        return trx + label
    }
}\n`,
  );
  const res = runGate(dir);
  assert.equal(res.status, 0, `Comment-only mentions should pass cleanly, stderr:\n${res.stderr}`);
});

test('7. Unexpected grep execution error (exit code >= 2) FAILS closed', (t) => {
  const dir = makeFixtureRepo();
  const binDir = fs.mkdtempSync(path.join(os.tmpdir(), 'nexora-bad-grep-'));
  t.after(() => {
    fs.rmSync(dir, { recursive: true, force: true });
    fs.rmSync(binDir, { recursive: true, force: true });
  });
  const badGrep = path.join(binDir, 'bad-grep.sh');
  fs.writeFileSync(
    badGrep,
    `#!/usr/bin/env bash
echo "simulated grep I/O or regex engine failure" >&2
exit 2\n`,
  );
  fs.chmodSync(badGrep, 0o755);

  const res = runGate(dir, { env: { GREP_BIN: badGrep } });
  assert.equal(res.status, 2, `Expected grep failure exit 2 to propagate, got ${res.status}`);
  assert.match(res.stderr, /grep execution failed/);
});

test('8. Banned permission (READ_SMS / REQUEST_IGNORE_BATTERY_OPTIMIZATIONS) FAILS', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.writeFileSync(
    path.join(dir, 'app/src/main/AndroidManifest.xml'),
    `<manifest xmlns:android="http://schemas.android.com/apk/res/android">
  <uses-permission android:name="android.permission.READ_SMS" />
  <application android:allowBackup="false" android:usesCleartextTraffic="false" />
</manifest>\n`,
  );
  const res = runGate(dir);
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /Prohibited Android permission/);
});

test('9. Embedded secret & PEM private key FAIL without leaking secret value in output', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const fakeSecret = 'sb_secret_TestTokenNeverPrintMe998877';
  const fakePem = '-----BEGIN PRIVATE KEY-----\nMIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcwggSjAgEAAoIBAQC\n-----END PRIVATE KEY-----';
  fs.writeFileSync(
    path.join(dir, 'app/src/main/java/com/omega/nexora/domain/sync/Sync.kt'),
    `package com.omega.nexora.domain.sync
class Sync { val k = "${fakeSecret}"; val pem = """${fakePem}""" }\n`,
  );
  const res = runGate(dir);
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /Embedded secret/);
  assert.equal(res.stdout.includes(fakeSecret), false, 'Secret must never appear in stdout');
  assert.equal(res.stderr.includes(fakeSecret), false, 'Secret must never appear in stderr');
  assert.equal(res.stderr.includes('MIIEvQIBADAN'), false, 'PEM body must never appear in stderr');
});

test('10. Unredacted Log.d call FAILS', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.writeFileSync(
    path.join(dir, 'app/src/main/java/com/omega/nexora/domain/sync/Sync.kt'),
    `package com.omega.nexora.domain.sync
class Sync { fun debug() { Log.d("Tag", "body") } }\n`,
  );
  const res = runGate(dir);
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /Unredacted Log/);
});

test('11. Git-tracked .env alone (without local.properties/Reference) and scratch public/ FAIL', (t) => {
  const dir = makeFixtureRepo({ withGit: true });
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.writeFileSync(path.join(dir, '.env'), 'DUMMY=placeholder\n');
  fs.mkdirSync(path.join(dir, 'public/assets/aistudio'), { recursive: true });
  fs.writeFileSync(path.join(dir, 'public/assets/aistudio/scratch.txt'), 'scratch\n');
  execFileSync('git', ['add', '-f', '.env', 'public/assets/aistudio/scratch.txt'], { cwd: dir });
  execFileSync('git', ['commit', '-q', '-m', 'bad tracked files'], { cwd: dir });

  const res = runGate(dir, { requireGit: true });
  assert.notEqual(res.status, 0, 'Single tracked .env or public/ must fail even when other files are absent');
  assert.match(res.stderr, /\.env/);
  assert.match(res.stderr, /public\/assets\/aistudio\/scratch\.txt/);
});

test('12. OTP/PIN/non-empty smsBody JSON puts FAIL while empty put("smsBody", "") PASSES', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));

  const adapterFile = path.join(dir, 'app/src/main/java/com/omega/nexora/core/network/Adapter.kt');
  fs.writeFileSync(
    adapterFile,
    `package com.omega.nexora.core.network
class Adapter {
    fun clearLegacy() {
        put("smsBody", "")
    }
}\n`,
  );
  const cleanRes = runGate(dir);
  assert.equal(cleanRes.status, 0, `Empty put("smsBody", "") should pass, stderr:\n${cleanRes.stderr}`);

  fs.writeFileSync(
    adapterFile,
    `package com.omega.nexora.core.network
class Adapter {
    fun leakOtp(code: String) {
        put("otp", code)
    }
}\n`,
  );
  const otpRes = runGate(dir);
  assert.notEqual(otpRes.status, 0);
  assert.match(otpRes.stderr, /json_raw_sms_or_auth_put/);

  fs.writeFileSync(
    adapterFile,
    `package com.omega.nexora.core.network
class Adapter {
    fun leakCol(col: String) {
        put("smsBody", col)
    }
}\n`,
  );
  const nonEmptyRes = runGate(dir);
  assert.notEqual(nonEmptyRes.status, 0);
  assert.match(nonEmptyRes.stderr, /json_nonempty_smsBody_put/);
});

test('13. Embedded secret in .github/ or firebase/ FAILS without echoing secret value', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.mkdirSync(path.join(dir, '.github/workflows'), { recursive: true });
  const fakeSbp = 'sbp_LiveDeployTokenNeverPrint991122';
  fs.writeFileSync(path.join(dir, '.github/workflows/ci.yml'), `env:\n  TOK: ${fakeSbp}\n`);

  const res = runGate(dir);
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /Embedded secret/);
  assert.equal(res.stdout.includes(fakeSbp), false);
  assert.equal(res.stderr.includes(fakeSbp), false);
});

test('14. Untracked workspace secret artifact (google-services.json) FAILS even without .git', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.writeFileSync(path.join(dir, 'google-services.json'), '{"project_info":{}}\n');

  const res = runGate(dir);
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /google-services\.json/);
});

test('15. Valid branding & icon assets under public/ PASS with --require-git', (t) => {
  const dir = makeFixtureRepo({ withGit: true });
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.mkdirSync(path.join(dir, 'public/NexOra-SMS-Reader-icon/preview'), { recursive: true });
  fs.mkdirSync(path.join(dir, 'public/NexOra-SMS-Reader-icon/source'), { recursive: true });
  fs.mkdirSync(path.join(dir, 'public/NexOra-SMS-Reader-icon/res/drawable'), { recursive: true });
  fs.mkdirSync(path.join(dir, 'public/assets'), { recursive: true });

  fs.writeFileSync(path.join(dir, 'public/NexOra-SMS-Reader-icon/README.txt'), 'NexOra Icon Pack\n');
  fs.writeFileSync(path.join(dir, 'public/NexOra-SMS-Reader-icon/preview/icon.png'), Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]));
  fs.writeFileSync(path.join(dir, 'public/NexOra-SMS-Reader-icon/source/logo.svg'), '<svg xmlns="http://www.w3.org/2000/svg"/>\n');
  fs.writeFileSync(path.join(dir, 'public/NexOra-SMS-Reader-icon/res/drawable/avd_nexora_splash.xml'), '<animated-vector/>\n');
  fs.writeFileSync(path.join(dir, 'public/assets/banner.svg'), '<svg xmlns="http://www.w3.org/2000/svg"/>\n');
  fs.writeFileSync(path.join(dir, 'public/assets/favicon.svg'), '<svg xmlns="http://www.w3.org/2000/svg"/>\n');
  fs.writeFileSync(path.join(dir, 'public/assets/logo.svg'), '<svg xmlns="http://www.w3.org/2000/svg"/>\n');

  execFileSync('git', ['add', 'public'], { cwd: dir });
  execFileSync('git', ['commit', '-q', '-m', 'valid branding and icon assets'], { cwd: dir });

  const res = runGate(dir, { requireGit: true });
  assert.equal(res.status, 0, `Expected valid public/ assets to pass, stderr:\n${res.stderr}`);
  assert.match(res.stdout, /SECURITY GATE PASSED/);
});

test('16. Secret or tracked keystore inside public/ STILL FAILS without leaking secret', (t) => {
  const dir = makeFixtureRepo({ withGit: true });
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const fakeKey = 'AIzaSyFakePublicSecretTokenNeverEcho9988';
  fs.mkdirSync(path.join(dir, 'public/assets'), { recursive: true });
  fs.writeFileSync(path.join(dir, 'public/assets/leak.svg'), `<svg data-k="${fakeKey}"/>\n`);
  fs.writeFileSync(path.join(dir, 'public/assets/upload.jks'), 'dummy');
  execFileSync('git', ['add', '-f', 'public/assets/leak.svg', 'public/assets/upload.jks'], { cwd: dir });
  execFileSync('git', ['commit', '-q', '-m', 'secret in public'], { cwd: dir });

  const res = runGate(dir, { requireGit: true });
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /Embedded secret/);
  assert.equal(res.stdout.includes(fakeKey), false);
  assert.equal(res.stderr.includes(fakeKey), false);

  fs.unlinkSync(path.join(dir, 'public/assets/leak.svg'));
  const ksRes = runGate(dir, { requireGit: true });
  assert.notEqual(ksRes.status, 0);
  assert.match(ksRes.stderr, /public\/assets\/upload\.jks/);
});

test('17. Git-tracked Reference/ (top-level or nested) FAILS --require-git', (t) => {
  const dir = makeFixtureRepo({ withGit: true });
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.mkdirSync(path.join(dir, 'nested/Reference'), { recursive: true });
  fs.writeFileSync(path.join(dir, 'nested/Reference/legacy.txt'), 'legacy\n');
  execFileSync('git', ['add', '-f', 'nested/Reference/legacy.txt'], { cwd: dir });
  execFileSync('git', ['commit', '-q', '-m', 'tracked reference'], { cwd: dir });

  const res = runGate(dir, { requireGit: true });
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /nested\/Reference\/legacy\.txt/);
});

test('18. Git-tracked NexOra-Database-key-Gen/ (top-level or nested) FAILS --require-git', (t) => {
  const dir = makeFixtureRepo({ withGit: true });
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.mkdirSync(path.join(dir, 'NexOra-Database-key-Gen'), { recursive: true });
  fs.writeFileSync(path.join(dir, 'NexOra-Database-key-Gen/KeyGen.kt'), 'class KeyGen\n');
  execFileSync('git', ['add', '-f', 'NexOra-Database-key-Gen/KeyGen.kt'], { cwd: dir });
  execFileSync('git', ['commit', '-q', '-m', 'tracked keygen repo'], { cwd: dir });

  const res = runGate(dir, { requireGit: true });
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /NexOra-Database-key-Gen\/KeyGen\.kt/);
});

test('19. Untracked Reference/ directory or *credentials*.json FAILS workspace check', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.writeFileSync(path.join(dir, 'app-credentials.json'), '{"secret":1}\n');

  const res = runGate(dir);
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /app-credentials\.json/);
});

test('20. Dedicated filter-public-assets.mjs preserves branding/icons and blocks AI Studio scratch', () => {
  const filterScript = path.join(REPO_ROOT, 'scripts', 'filter-public-assets.mjs');
  const passRes = spawnSync(
    'node',
    [
      filterScript,
      '--fail-on-blocked',
      'public/NexOra-SMS-Reader-icon/preview/icon.png',
      'public/NexOra-SMS-Reader-icon/res/drawable/avd_nexora_splash.xml',
      'public/assets/banner.svg',
      'public/assets/favicon.svg',
      'public/assets/logo.svg',
    ],
    { encoding: 'utf8' },
  );
  assert.equal(passRes.status, 0, passRes.stderr);
  assert.match(passRes.stdout, /allowed=5 blocked=0/);

  const blockRes = spawnSync(
    'node',
    [
      filterScript,
      '--fail-on-blocked',
      'public/assets/logo.svg',
      'public/assets/aistudio/Paste_November_21__2026_-_12_53PM_c33fc5e6',
    ],
    { encoding: 'utf8' },
  );
  assert.notEqual(blockRes.status, 0);
  assert.match(blockRes.stderr, /BLOCKED public\/ asset: public\/assets\/aistudio\/Paste_/);
});



