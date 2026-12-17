#!/usr/bin/env node
/**
 * NexOra — Release Certificate Integrity & Signing Verifier Regression Suite (Phase 6.8)
 *
 * Uses node:test against strictly ephemeral keystores and temporary test APK/AAB artifacts
 * created inside os.tmpdir() (automatically deleted after every test). Never creates or reads
 * production release keys, and never modifies debug.keystore*.
 */
import assert from 'node:assert/strict';
import { execFileSync, spawnSync } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import test from 'node:test';

const REPO_ROOT = process.cwd();
const VERIFY_SCRIPT = path.join(REPO_ROOT, 'scripts', 'verify-release-signing.sh');

function resolveAndroidTools() {
  const sdkRoot = process.env.ANDROID_SDK_ROOT || process.env.ANDROID_HOME || '/opt/android/sdk';
  const buildToolsDir = path.join(sdkRoot, 'build-tools');
  const platformsDir = path.join(sdkRoot, 'platforms');

  const btVersions = fs
    .readdirSync(buildToolsDir, { withFileTypes: true })
    .filter((d) => d.isDirectory())
    .map((d) => d.name)
    .sort((a, b) => a.localeCompare(b, undefined, { numeric: true }));
  const latestBt = btVersions.at(-1);
  if (!latestBt) throw new Error(`No Android build-tools found under ${buildToolsDir}`);

  const apksigner = path.join(buildToolsDir, latestBt, 'apksigner');
  const aapt2 = path.join(buildToolsDir, latestBt, 'aapt2');

  const jars = fs
    .readdirSync(platformsDir, { withFileTypes: true })
    .filter((d) => d.isDirectory())
    .map((d) => path.join(platformsDir, d.name, 'android.jar'))
    .filter((p) => fs.existsSync(p));
  const androidJar = jars.at(-1);
  if (!androidJar) throw new Error(`No android.jar found under ${platformsDir}`);

  return { apksigner, aapt2, androidJar };
}

const { apksigner, aapt2, androidJar } = resolveAndroidTools();

function createEphemeralKeystore(dir, filename, { alias, storePass, keyPass, dname }) {
  const ksPath = path.join(dir, filename);
  execFileSync('keytool', [
    '-genkeypair',
    '-keystore',
    ksPath,
    '-storetype',
    'PKCS12',
    '-storepass',
    storePass,
    '-alias',
    alias,
    '-keypass',
    keyPass,
    '-keyalg',
    'RSA',
    '-keysize',
    '2048',
    '-validity',
    '365',
    '-dname',
    dname,
  ]);
  return ksPath;
}

function buildUnsignedApk(dir, name, { debuggable = false } = {}) {
  const manifestPath = path.join(dir, `${name}-AndroidManifest.xml`);
  const debugAttr = debuggable ? ' android:debuggable="true"' : '';
  fs.writeFileSync(
    manifestPath,
    `<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="com.omega.nexora"
    android:versionCode="1"
    android:versionName="1.0">
    <uses-sdk android:minSdkVersion="24" android:targetSdkVersion="36" />
    <application android:label="NexOraTest"${debugAttr} />
</manifest>
`,
  );
  const apkOut = path.join(dir, `${name}-unsigned.apk`);
  execFileSync(aapt2, ['link', '-I', androidJar, '--manifest', manifestPath, '-o', apkOut]);
  return apkOut;
}

function signApk(unsignedApk, signedApk, { ksPath, alias, storePass, keyPass }) {
  fs.copyFileSync(unsignedApk, signedApk);
  execFileSync(apksigner, [
    'sign',
    '--ks',
    ksPath,
    '--ks-key-alias',
    alias,
    '--ks-pass',
    `pass:${storePass}`,
    '--key-pass',
    `pass:${keyPass}`,
    '--v2-signing-enabled',
    'true',
    '--out',
    signedApk,
    unsignedApk,
  ]);
  return signedApk;
}

function buildAndSignAab(dir, name, { ksPath, alias, storePass, keyPass }) {
  const aabPath = path.join(dir, `${name}.aab`);
  const bundleContentDir = path.join(dir, `${name}-aab-src`);
  fs.mkdirSync(path.join(bundleContentDir, 'base', 'manifest'), { recursive: true });
  fs.writeFileSync(path.join(bundleContentDir, 'BundleConfig.pb'), 'dummy-bundle-config');
  fs.writeFileSync(path.join(bundleContentDir, 'base', 'manifest', 'AndroidManifest.xml'), 'dummy-manifest');
  execFileSync('zip', ['-qr', aabPath, 'BundleConfig.pb', 'base'], { cwd: bundleContentDir });
  execFileSync('jarsigner', [
    '-keystore',
    ksPath,
    '-storepass',
    storePass,
    '-keypass',
    keyPass,
    aabPath,
    alias,
  ]);
  return aabPath;
}

function runVerifier(args, { storePass } = {}) {
  const env = { ...process.env };
  delete env.STORE_PASS;
  delete env.STORE_PASSWORD;
  if (storePass !== undefined) {
    env.STORE_PASS = storePass;
  }
  return spawnSync('bash', [VERIFY_SCRIPT, ...args], { encoding: 'utf8', env });
}

function createSharedFixture() {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'nexora-signing-test-'));

  const storePassA = 'EphemeralTestStorePassA!98';
  const storePassB = 'EphemeralTestStorePassB!76';
  const debugPass = 'android';

  const ksA = createEphemeralKeystore(dir, 'key-a.p12', {
    alias: 'upload',
    storePass: storePassA,
    keyPass: storePassA,
    dname: 'CN=NexOra Release Test A,O=NexOra,C=US',
  });
  const ksB = createEphemeralKeystore(dir, 'key-b.p12', {
    alias: 'upload',
    storePass: storePassB,
    keyPass: storePassB,
    dname: 'CN=NexOra Rogue Key B,O=Other,C=US',
  });
  const ksDebug = createEphemeralKeystore(dir, 'debug-test.p12', {
    alias: 'androiddebugkey',
    storePass: debugPass,
    keyPass: debugPass,
    dname: 'CN=Android Debug,O=Android,C=US',
  });

  const unsignedReleaseApk = buildUnsignedApk(dir, 'rel', { debuggable: false });
  const unsignedDebugApk = buildUnsignedApk(dir, 'dbg', { debuggable: true });

  const releaseApkA = signApk(unsignedReleaseApk, path.join(dir, 'app-release-a.apk'), {
    ksPath: ksA,
    alias: 'upload',
    storePass: storePassA,
    keyPass: storePassA,
  });
  const releaseApkB = signApk(unsignedReleaseApk, path.join(dir, 'app-release-b.apk'), {
    ksPath: ksB,
    alias: 'upload',
    storePass: storePassB,
    keyPass: storePassB,
  });
  const debugSignedReleaseApk = signApk(unsignedReleaseApk, path.join(dir, 'app-debugcert.apk'), {
    ksPath: ksDebug,
    alias: 'androiddebugkey',
    storePass: debugPass,
    keyPass: debugPass,
  });
  const debugSignedDebugApk = signApk(unsignedDebugApk, path.join(dir, 'app-debug.apk'), {
    ksPath: ksDebug,
    alias: 'androiddebugkey',
    storePass: debugPass,
    keyPass: debugPass,
  });

  const aabA = buildAndSignAab(dir, 'app-release-a', {
    ksPath: ksA,
    alias: 'upload',
    storePass: storePassA,
    keyPass: storePassA,
  });
  const aabB = buildAndSignAab(dir, 'app-release-b', {
    ksPath: ksB,
    alias: 'upload',
    storePass: storePassB,
    keyPass: storePassB,
  });
  const aabDebug = buildAndSignAab(dir, 'app-debug-aab', {
    ksPath: ksDebug,
    alias: 'androiddebugkey',
    storePass: debugPass,
    keyPass: debugPass,
  });

  const validMapping = path.join(dir, 'mapping.txt');
  fs.writeFileSync(validMapping, 'com.omega.nexora.MainActivity -> a.a:\n');
  const emptyMapping = path.join(dir, 'empty-mapping.txt');
  fs.writeFileSync(emptyMapping, '');
  const checksums = path.join(dir, 'checksums.sha256');

  return {
    dir,
    ksA,
    ksB,
    ksDebug,
    storePassA,
    storePassB,
    debugPass,
    releaseApkA,
    releaseApkB,
    debugSignedReleaseApk,
    debugSignedDebugApk,
    aabA,
    aabB,
    aabDebug,
    validMapping,
    emptyMapping,
    checksums,
  };
}

let f;
test.before(() => {
  f = createSharedFixture();
});

test.after(() => {
  if (f?.dir) {
    fs.rmSync(f.dir, { recursive: true, force: true });
  }
});

test('1. Matching APK certificate against keystore + alias PASSES', () => {
  const res = runVerifier(
    [
      '--apk', f.releaseApkA,
      '--mapping', f.validMapping,
      '--keystore', f.ksA,
      '--alias', 'upload',
      '--checksums', f.checksums,
    ],
    { storePass: f.storePassA },
  );
  assert.equal(res.status, 0, res.stderr);
  assert.match(res.stdout, /Expected keystore certificate SHA-256 \(upload\):/);
  assert.match(res.stdout, /Signing verification completed cleanly/);
  assert.equal(res.stdout.includes(f.storePassA), false);
});

test('2. Mismatched APK certificate against expected keystore FAILS', () => {
  const res = runVerifier(
    [
      '--apk', f.releaseApkB,
      '--mapping', f.validMapping,
      '--keystore', f.ksA,
      '--alias', 'upload',
      '--checksums', f.checksums,
    ],
    { storePass: f.storePassA },
  );
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /APK signer certificate SHA-256 .* does NOT match expected keystore certificate/);
});

test('3. Matching AAB certificate against keystore + alias PASSES', () => {
  const res = runVerifier(
    [
      '--aab', f.aabA,
      '--mapping', f.validMapping,
      '--keystore', f.ksA,
      '--alias', 'upload',
      '--checksums', f.checksums,
    ],
    { storePass: f.storePassA },
  );
  assert.equal(res.status, 0, res.stderr);
  assert.match(res.stdout, /AAB signer certificate SHA-256:/);
  assert.match(res.stdout, /Signing verification completed cleanly/);
});

test('4. Mismatched AAB certificate against expected keystore FAILS', () => {
  const res = runVerifier(
    [
      '--aab', f.aabB,
      '--mapping', f.validMapping,
      '--keystore', f.ksA,
      '--alias', 'upload',
      '--checksums', f.checksums,
    ],
    { storePass: f.storePassA },
  );
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /AAB signer certificate SHA-256 .* does NOT match expected keystore certificate/);
});

test('5. Missing keystore FAILS cleanly', () => {
  const res = runVerifier(
    [
      '--apk', f.releaseApkA,
      '--keystore', path.join(f.dir, 'nonexistent.jks'),
      '--alias', 'upload',
      '--checksums', f.checksums,
    ],
    { storePass: f.storePassA },
  );
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /Keystore not found/);
});

test('6. Missing alias in keystore FAILS cleanly', () => {
  const res = runVerifier(
    [
      '--apk', f.releaseApkA,
      '--keystore', f.ksA,
      '--alias', 'missing_alias',
      '--checksums', f.checksums,
    ],
    { storePass: f.storePassA },
  );
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /Invalid keystore password or missing alias 'missing_alias'/);
});

test('7. Invalid or missing keystore password FAILS without printing password', () => {
  const wrongPass = 'WrongSecretPasswordShouldNeverPrint!42';
  const badRes = runVerifier(
    [
      '--apk', f.releaseApkA,
      '--keystore', f.ksA,
      '--alias', 'upload',
      '--checksums', f.checksums,
    ],
    { storePass: wrongPass },
  );
  assert.notEqual(badRes.status, 0);
  assert.match(badRes.stderr, /Invalid keystore password or missing alias/);
  assert.equal(badRes.stdout.includes(wrongPass), false);
  assert.equal(badRes.stderr.includes(wrongPass), false);

  const missingPassRes = runVerifier(
    [
      '--apk', f.releaseApkA,
      '--keystore', f.ksA,
      '--alias', 'upload',
      '--checksums', f.checksums,
    ],
  );
  assert.notEqual(missingPassRes.status, 0);
  assert.match(missingPassRes.stderr, /STORE_PASS .* required/);
});

test('8. Empty or missing R8 mapping file FAILS', () => {
  const emptyRes = runVerifier(
    [
      '--apk', f.releaseApkA,
      '--mapping', f.emptyMapping,
      '--keystore', f.ksA,
      '--alias', 'upload',
      '--checksums', f.checksums,
    ],
    { storePass: f.storePassA },
  );
  assert.notEqual(emptyRes.status, 0);
  assert.match(emptyRes.stderr, /R8 mapping file missing or empty/);
});

test('9. Debug certificate on APK or AAB without --allow-debug FAILS', () => {
  const apkRes = runVerifier(
    [
      '--apk', f.debugSignedReleaseApk,
      '--mapping', f.validMapping,
      '--checksums', f.checksums,
    ],
  );
  assert.notEqual(apkRes.status, 0);
  assert.match(apkRes.stderr, /Release APK appears to be signed with the Android Debug certificate/);

  const aabRes = runVerifier(
    [
      '--aab', f.aabDebug,
      '--mapping', f.validMapping,
      '--checksums', f.checksums,
    ],
  );
  assert.notEqual(aabRes.status, 0);
  assert.match(aabRes.stderr, /Release AAB appears to be signed with the Android Debug certificate/);
});

test('10. Valid debug-only verification with --allow-debug and debug keystore PASSES', () => {
  const res = runVerifier(
    [
      '--apk', f.debugSignedDebugApk,
      '--keystore', f.ksDebug,
      '--alias', 'androiddebugkey',
      '--allow-debug',
      '--checksums', f.checksums,
    ],
    { storePass: f.debugPass },
  );
  assert.equal(res.status, 0, res.stderr);
  assert.match(res.stdout, /Expected keystore certificate SHA-256 \(androiddebugkey\):/);
  assert.match(res.stdout, /Signing verification completed cleanly/);
});
