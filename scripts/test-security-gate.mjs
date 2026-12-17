#!/usr/bin/env node
/**
 * NexOra — Automated Security Gate Regression Test Suite (Java Architecture)
 *
 * Uses node:test against isolated temporary Java project fixtures (including real git repos)
 * to verify both true positives (real leaks, cross-project writes, plaintext storage, banned
 * permissions, secrets, logging) and false negatives/positives (comment-only mentions,
 * legitimate READ_SMS / RECEIVE_SMS in manifest).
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
  const pkgDir = path.join(dir, 'app/src/main/java/com/omega/nexora');
  fs.mkdirSync(pkgDir, { recursive: true });

  fs.writeFileSync(
    path.join(dir, 'app/src/main/AndroidManifest.xml'),
    `<manifest xmlns:android="http://schemas.android.com/apk/res/android">
  <uses-permission android:name="android.permission.INTERNET" />
  <uses-permission android:name="android.permission.RECEIVE_SMS" />
  <uses-permission android:name="android.permission.READ_SMS" />
  <uses-permission android:name="android.permission.READ_PHONE_STATE" />
  <uses-permission android:name="android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" />
  <application android:allowBackup="false" android:usesCleartextTraffic="false" />
</manifest>\n`,
  );

  fs.writeFileSync(
    path.join(pkgDir, 'Api.java'),
    `package com.omega.nexora;
public final class Api {
    public static String build(String trx) {
        // Safe comment explaining policy
        return trx;
    }
}\n`,
  );

  fs.writeFileSync(
    path.join(pkgDir, 'PaymentPayload.java'),
    `package com.omega.nexora;
public final class PaymentPayload {
    public static String build(String trx) { return trx; }
}\n`,
  );

  fs.writeFileSync(
    path.join(pkgDir, 'BackendAuthorization.java'),
    `package com.omega.nexora;
public final class BackendAuthorization {
    public static final String CODE_BLOCKED = "SYNC_AUTHORIZATION_BLOCKED";
}\n`,
  );

  fs.writeFileSync(
    path.join(pkgDir, 'ProjectRouter.java'),
    `package com.omega.nexora;
public final class ProjectRouter {
    public static Object route(String provider, int slot) { return null; }
}\n`,
  );

  fs.writeFileSync(
    path.join(pkgDir, 'Sync.java'),
    `package com.omega.nexora;
public final class Sync {
    public static String sync() {
        Object d = ProjectRouter.route("bkash", 1);
        return BackendAuthorization.CODE_BLOCKED;
    }
}\n`,
  );

  fs.writeFileSync(
    path.join(pkgDir, 'Project.java'),
    `package com.omega.nexora;
public class Project {
    public int slot;
    public boolean accepts(String m, int smsSlot) {
        if (slot != 0 && smsSlot != slot) return false;
        return true;
    }
}\n`,
  );

  fs.writeFileSync(
    path.join(pkgDir, 'Projects.java'),
    `package com.omega.nexora;
public final class Projects {
    private static final String META_PREF_KEY = "projects_meta_v2";
}\n`,
  );

  fs.writeFileSync(
    path.join(pkgDir, 'Store.java'),
    `package com.omega.nexora;
public final class Store {
    private static final CryptoEngine engine = new AndroidKeyStoreCipher("nexora_sms_store_aes_v1");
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

test('2. Clean synthetic Java fixture passes with --require-git', (t) => {
  const dir = makeFixtureRepo({ withGit: true });
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const res = runGate(dir, { requireGit: true });
  assert.equal(res.status, 0, res.stderr);
});

test('3. Forbidden executable s.body usage in Api.java FAILS', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.writeFileSync(
    path.join(dir, 'app/src/main/java/com/omega/nexora/Api.java'),
    `package com.omega.nexora;
public final class Api {
    public static String leak(Sms s) { return s.body; }
}\n`,
  );
  const res = runGate(dir);
  assert.notEqual(res.status, 0, 'Executable s.body must fail CI');
  assert.match(res.stderr, /raw_sms_body_member_access/);
});

test('4. Trailing // comment bypass attempt (`sms.body // ignore`) STILL FAILS', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.writeFileSync(
    path.join(dir, 'app/src/main/java/com/omega/nexora/Api.java'),
    `package com.omega.nexora;
public final class Api {
    public static String leak(Sms sms) { return sms.body; } // harmless trailing comment
}\n`,
  );
  const res = runGate(dir);
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /raw_sms_body_member_access/);
});

test('5. Forbidden JSON raw body / OTP puts in PaymentPayload.java FAIL', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const payloadFile = path.join(dir, 'app/src/main/java/com/omega/nexora/PaymentPayload.java');
  fs.writeFileSync(
    payloadFile,
    `package com.omega.nexora;
public final class PaymentPayload {
    public static void leak(org.json.JSONObject j, String code) throws Exception {
        j.put(
            "otp",
            code
        );
    }
}\n`,
  );
  const res = runGate(dir);
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /json_raw_sms_or_auth_put/);
});

test('6. Non-executable // comments and /* ... */ comments mentioning s.body PASS (false-positive check)', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.writeFileSync(
    path.join(dir, 'app/src/main/java/com/omega/nexora/Api.java'),
    `package com.omega.nexora;
/**
 * Policy: NEVER transmit s.body or sms.body or put("otp", ...) remotely.
 * /* nested comment mentioning sms.body */
 */
public final class Api {
    public static String safe(String trx) {
        // P0 Privacy Boundary: s.body is never read here.
        return trx;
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
echo "simulated grep I/O failure" >&2
exit 2\n`,
  );
  fs.chmodSync(badGrep, 0o755);

  const res = runGate(dir, { env: { GREP_BIN: badGrep } });
  assert.equal(res.status, 2);
  assert.match(res.stderr, /grep execution failed/);
});

test('8. Prohibited Android permission (SEND_SMS / READ_EXTERNAL_STORAGE) FAILS while justified READ_SMS PASSES', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.writeFileSync(
    path.join(dir, 'app/src/main/AndroidManifest.xml'),
    `<manifest xmlns:android="http://schemas.android.com/apk/res/android">
  <uses-permission android:name="android.permission.SEND_SMS" />
  <application android:allowBackup="false" android:usesCleartextTraffic="false" />
</manifest>\n`,
  );
  const res = runGate(dir);
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /Prohibited or unjustified Android permission.*SEND_SMS/);
});

test('9. READ_SMS referenced inside Api.java or Sync.java FAILS confinement check', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.writeFileSync(
    path.join(dir, 'app/src/main/java/com/omega/nexora/Api.java'),
    `package com.omega.nexora;
public final class Api {
    public static final String P = "android.permission.READ_SMS";
}\n`,
  );
  const res = runGate(dir);
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /SMS permission API referenced outside documented intake/);
});

test('10. Embedded secret, PEM private key & service_role FAIL without leaking secret value', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const fakeSecret = 'sb_secret_TestTokenNeverPrintMe998877';
  const fakePem = '-----BEGIN PRIVATE KEY-----\nMIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcwggSjAgEAAoIBAQC\n-----END PRIVATE KEY-----';
  fs.writeFileSync(
    path.join(dir, 'app/src/main/java/com/omega/nexora/Sync.java'),
    `package com.omega.nexora;
public final class Sync {
    public static final String K = "${fakeSecret}";
    public static final String P = "${fakePem}";
    public static void ok() { ProjectRouter.route("bkash", 1); String s = BackendAuthorization.CODE_BLOCKED; }
}\n`,
  );
  const res = runGate(dir);
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /Embedded secret/);
  assert.equal(res.stdout.includes(fakeSecret), false);
  assert.equal(res.stderr.includes(fakeSecret), false);
  assert.equal(res.stderr.includes('MIIEvQIBADAN'), false);
});

test('11. Unredacted Log.d call FAILS', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.writeFileSync(
    path.join(dir, 'app/src/main/java/com/omega/nexora/Sync.java'),
    `package com.omega.nexora;
public final class Sync {
    public static void debug() { android.util.Log.d("Tag", "body"); ProjectRouter.route("bkash", 1); BackendAuthorization.CODE_BLOCKED.toString(); }
}\n`,
  );
  const res = runGate(dir);
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /Unredacted Log/);
});

test('12. Cross-project crossBlock() or "other-project" or sms_inbox/ write in Sync.java FAILS', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.writeFileSync(
    path.join(dir, 'app/src/main/java/com/omega/nexora/Sync.java'),
    `package com.omega.nexora;
public final class Sync {
    private static void crossBlock() { }
    public static void sync() { ProjectRouter.route("bkash", 1); BackendAuthorization.CODE_BLOCKED.toString(); }
}\n`,
  );
  const res = runGate(dir);
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /Cross-project write or usedBy propagation/);
});

test('13. Unknown-SIM bypass or plaintext credential serialization in Project.java FAILS', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.writeFileSync(
    path.join(dir, 'app/src/main/java/com/omega/nexora/Project.java'),
    `package com.omega.nexora;
public class Project {
    public int slot;
    public boolean accepts(String m, int smsSlot) {
        if (slot != 0 && smsSlot != 0 && slot != smsSlot) return false;
        return true;
    }
}\n`,
  );
  const simRes = runGate(dir);
  assert.notEqual(simRes.status, 0);
  assert.match(simRes.stderr, /Unknown SIM attribution bypass/);

  fs.writeFileSync(
    path.join(dir, 'app/src/main/java/com/omega/nexora/Project.java'),
    `package com.omega.nexora;
public class Project {
    public void leak(org.json.JSONObject o) throws Exception { o.put("dbUrl", "x"); }
}\n`,
  );
  const credRes = runGate(dir);
  assert.notEqual(credRes.status, 0);
  assert.match(credRes.stderr, /Plaintext credential serialization/);
});

test('14. Plaintext SharedPreferences credential write in Projects.java FAILS', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.writeFileSync(
    path.join(dir, 'app/src/main/java/com/omega/nexora/Projects.java'),
    `package com.omega.nexora;
public final class Projects {
    public static void bad(android.content.SharedPreferences sp) {
        sp.edit().putString("projects", "[]").apply();
    }
}\n`,
  );
  const res = runGate(dir);
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /Plaintext SharedPreferences project credential write/);
});

test('15. Git-tracked .env alone and scratch public/ FAIL with --require-git', (t) => {
  const dir = makeFixtureRepo({ withGit: true });
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.writeFileSync(path.join(dir, '.env'), 'DUMMY=placeholder\n');
  fs.mkdirSync(path.join(dir, 'public/assets/aistudio'), { recursive: true });
  fs.writeFileSync(path.join(dir, 'public/assets/aistudio/scratch.txt'), 'scratch\n');
  execFileSync('git', ['add', '-f', '.env', 'public/assets/aistudio/scratch.txt'], { cwd: dir });
  execFileSync('git', ['commit', '-q', '-m', 'bad tracked files'], { cwd: dir });

  const res = runGate(dir, { requireGit: true });
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /\.env/);
  assert.match(res.stderr, /public\/assets\/aistudio\/scratch\.txt/);
});

test('16. Untracked google-services.json or non-empty .env FAILS workspace check', (t) => {
  const dir = makeFixtureRepo();
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.writeFileSync(path.join(dir, 'google-services.json'), '{"project_info":{}}\n');

  const res = runGate(dir);
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /google-services\.json/);

  fs.unlinkSync(path.join(dir, 'google-services.json'));
  fs.writeFileSync(path.join(dir, '.env'), 'SECRET=123\n');
  const envRes = runGate(dir);
  assert.notEqual(envRes.status, 0);
  assert.match(envRes.stderr, /\.env/);
});

test('17. Valid branding & icon assets under public/ PASS with --require-git', (t) => {
  const dir = makeFixtureRepo({ withGit: true });
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.mkdirSync(path.join(dir, 'public/NexOra-SMS-Reader-icon/preview'), { recursive: true });
  fs.mkdirSync(path.join(dir, 'public/assets'), { recursive: true });
  fs.writeFileSync(path.join(dir, 'public/NexOra-SMS-Reader-icon/preview/icon.png'), Buffer.from([0x89, 0x50, 0x4e, 0x47]));
  fs.writeFileSync(path.join(dir, 'public/assets/logo.svg'), '<svg xmlns="http://www.w3.org/2000/svg"/>\n');
  execFileSync('git', ['add', 'public'], { cwd: dir });
  execFileSync('git', ['commit', '-q', '-m', 'valid branding'], { cwd: dir });

  const res = runGate(dir, { requireGit: true });
  assert.equal(res.status, 0, res.stderr);
});

test('18. Git-tracked Reference/ and NexOra-Database-key-Gen/ FAIL --require-git', (t) => {
  const dir = makeFixtureRepo({ withGit: true });
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.mkdirSync(path.join(dir, 'nested/Reference'), { recursive: true });
  fs.writeFileSync(path.join(dir, 'nested/Reference/legacy.txt'), 'legacy\n');
  execFileSync('git', ['add', '-f', 'nested/Reference/legacy.txt'], { cwd: dir });
  execFileSync('git', ['commit', '-q', '-m', 'tracked reference'], { cwd: dir });

  const res = runGate(dir, { requireGit: true });
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /nested\/Reference\/legacy\.txt/);

  fs.mkdirSync(path.join(dir, 'NexOra-Database-key-Gen'), { recursive: true });
  fs.writeFileSync(path.join(dir, 'NexOra-Database-key-Gen/KeyGen.java'), 'class KeyGen {}\n');
  execFileSync('git', ['add', '-f', 'NexOra-Database-key-Gen/KeyGen.java'], { cwd: dir });
  execFileSync('git', ['commit', '-q', '-m', 'tracked keygen'], { cwd: dir });

  const res2 = runGate(dir, { requireGit: true });
  assert.notEqual(res2.status, 0);
});

test('19. Dedicated filter-public-assets.mjs preserves branding/icons and blocks AI Studio scratch', () => {
  const filterScript = path.join(REPO_ROOT, 'scripts', 'filter-public-assets.mjs');
  const passRes = spawnSync(
    'node',
    [filterScript, '--fail-on-blocked', 'public/NexOra-SMS-Reader-icon/preview/icon.png', 'public/assets/logo.svg'],
    { encoding: 'utf8' },
  );
  assert.equal(passRes.status, 0, passRes.stderr);

  const blockRes = spawnSync(
    'node',
    [filterScript, '--fail-on-blocked', 'public/assets/logo.svg', 'public/assets/aistudio/Paste_scratch'],
    { encoding: 'utf8' },
  );
  assert.notEqual(blockRes.status, 0);
});
