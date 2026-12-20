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

export function defaultSdkCandidates(platform = process.platform, env = process.env) {
  const candidates = [];
  if (env.ANDROID_SDK_ROOT) candidates.push(env.ANDROID_SDK_ROOT);
  if (env.ANDROID_HOME) candidates.push(env.ANDROID_HOME);
  if (platform === 'win32') {
    if (env.LOCALAPPDATA) candidates.push(path.join(env.LOCALAPPDATA, 'Android', 'Sdk'));
    if (env.USERPROFILE) candidates.push(path.join(env.USERPROFILE, 'AppData', 'Local', 'Android', 'Sdk'));
  } else if (platform === 'darwin') {
    if (env.HOME) candidates.push(path.join(env.HOME, 'Library', 'Android', 'sdk'));
  } else {
    if (env.HOME) candidates.push(path.join(env.HOME, 'Android', 'Sdk'));
  }
  candidates.push('/opt/android/sdk');
  return [...new Set(candidates.filter(Boolean))];
}

function findFirstTool(dir, candidates) {
  for (const name of candidates) {
    const full = path.join(dir, name);
    if (fs.existsSync(full) && fs.statSync(full).isFile()) {
      return full;
    }
  }
  return null;
}

export function resolveAndroidTools({
  platform = process.platform,
  env = process.env,
  sdkRoot: explicitSdkRoot = null,
} = {}) {
  const sdkCandidates = explicitSdkRoot ? [explicitSdkRoot] : defaultSdkCandidates(platform, env);
  const sdkRoot = sdkCandidates.find((p) => fs.existsSync(p));
  if (!sdkRoot) {
    throw new Error(
      `Android SDK not found. Checked: ${sdkCandidates.join(', ')}. Set ANDROID_SDK_ROOT or ANDROID_HOME.`,
    );
  }

  const buildToolsDir = path.join(sdkRoot, 'build-tools');
  const platformsDir = path.join(sdkRoot, 'platforms');
  if (!fs.existsSync(buildToolsDir)) {
    throw new Error(`Android build-tools directory missing under ${sdkRoot}`);
  }

  const btVersions = fs
    .readdirSync(buildToolsDir, { withFileTypes: true })
    .filter((d) => d.isDirectory())
    .map((d) => d.name)
    .sort((a, b) => a.localeCompare(b, undefined, { numeric: true }));
  const latestBt = btVersions.at(-1);
  if (!latestBt) {
    throw new Error(`No Android build-tools versions installed under ${buildToolsDir}`);
  }

  const btPath = path.join(buildToolsDir, latestBt);
  // On Windows, invoke apksigner's JAR directly through java.exe. Batch files require
  // cmd.exe with a dynamically built command string, which is unsafe for untrusted paths.
  const apksignerNames = platform === 'win32'
    ? ['lib/apksigner.jar']
    : ['apksigner', 'lib/apksigner.jar'];
  const aapt2Names = platform === 'win32'
    ? ['aapt2.exe', 'aapt2']
    : ['aapt2'];

  const apksigner = findFirstTool(btPath, apksignerNames);
  if (!apksigner) {
    throw new Error(
      `Missing apksigner in ${btPath} for platform '${platform}'. Tried: ${apksignerNames.join(', ')}`,
    );
  }

  const aapt2 = findFirstTool(btPath, aapt2Names);
  if (!aapt2) {
    throw new Error(
      `Missing aapt2 in ${btPath} for platform '${platform}'. Tried: ${aapt2Names.join(', ')}`,
    );
  }

  if (!fs.existsSync(platformsDir)) {
    throw new Error(`Android platforms directory missing under ${sdkRoot}`);
  }
  const jars = fs
    .readdirSync(platformsDir, { withFileTypes: true })
    .filter((d) => d.isDirectory())
    .map((d) => path.join(platformsDir, d.name, 'android.jar'))
    .filter((p) => fs.existsSync(p));
  const androidJar = jars.at(-1);
  if (!androidJar) {
    throw new Error(`No android.jar found under ${platformsDir}`);
  }

  return { sdkRoot, buildToolsVersion: latestBt, apksigner, aapt2, androidJar };
}

export function runAndroidTool(toolPath, args, { platform = process.platform, env = process.env } = {}) {
  // Node on Windows rejects direct spawn of .bat/.cmd files (EINVAL since libuv 1.48).
  // Never build a cmd.exe command string. Run JAR tools with java.exe and native
  // executables directly, so arguments stay in an argv array with shell: false.
  if (/\.(bat|cmd)$/i.test(toolPath)) {
    throw new Error(`Batch tool '${path.basename(toolPath)}' is not supported; use the JAR entry point instead.`);
  }
  const isJar = /\.jar$/i.test(toolPath);
  const javaBin = env.JAVA_HOME
    ? path.join(env.JAVA_HOME, 'bin', platform === 'win32' ? 'java.exe' : 'java')
    : 'java';
  const res = isJar
    ? spawnSync(javaBin, ['-jar', toolPath, ...args], { encoding: 'utf8', env, shell: false })
    : spawnSync(toolPath, args, { encoding: 'utf8', env, shell: false });

  if (res.error) {
    throw new Error(`Failed to execute '${toolPath}': ${res.error.message}`);
  }
  if (res.status !== 0) {
    const err = new Error(
      `Tool '${path.basename(toolPath)}' exited with status ${res.status}: ${(res.stderr || res.stdout || '').trim()}`,
    );
    err.exitCode = res.status;
    throw err;
  }
  return res;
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
  runAndroidTool(aapt2, ['link', '-I', androidJar, '--manifest', manifestPath, '-o', apkOut]);
  return apkOut;
}

function signApk(unsignedApk, signedApk, { ksPath, alias, storePass, keyPass }) {
  fs.copyFileSync(unsignedApk, signedApk);
  runAndroidTool(apksigner, [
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
  if (process.platform === 'win32') {
    execFileSync('jar', ['--create', '--file', aabPath, 'BundleConfig.pb', 'base'], { cwd: bundleContentDir });
  } else {
    execFileSync('zip', ['-qr', aabPath, 'BundleConfig.pb', 'base'], { cwd: bundleContentDir });
  }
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
    unsignedReleaseApk,
    unsignedDebugApk,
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
  assert.match(res.stdout, /RELEASE_SIGNING_STATUS=RELEASE_SIGNING_VERIFIED/);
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
  assert.match(res.stderr, /RELEASE_CERTIFICATE_MISMATCH:.*APK signer certificate SHA-256 .* does NOT match expected keystore certificate/);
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
  assert.match(res.stdout, /RELEASE_SIGNING_STATUS=RELEASE_SIGNING_VERIFIED/);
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
  assert.match(res.stderr, /RELEASE_CERTIFICATE_MISMATCH:.*AAB signer certificate SHA-256 .* does NOT match expected keystore certificate/);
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

test('11. Cross-platform tool discovery resolves apksigner.jar on Windows and apksigner on Linux/macOS', (t) => {
  const mockSdk = fs.mkdtempSync(path.join(os.tmpdir(), 'nexora-sdk-discover-'));
  t.after(() => fs.rmSync(mockSdk, { recursive: true, force: true }));

  const bt = path.join(mockSdk, 'build-tools', '36.1.0');
  const plat = path.join(mockSdk, 'platforms', 'android-36');
  fs.mkdirSync(path.join(bt, 'lib'), { recursive: true });
  fs.mkdirSync(plat, { recursive: true });
  fs.writeFileSync(path.join(plat, 'android.jar'), 'jar');
  fs.writeFileSync(path.join(bt, 'lib', 'apksigner.jar'), 'jar');
  fs.writeFileSync(path.join(bt, 'apksigner.bat'), '@echo off\r\n');
  fs.writeFileSync(path.join(bt, 'aapt2.exe'), 'exe');
  fs.writeFileSync(path.join(bt, 'apksigner'), '#!/bin/sh\n');
  fs.writeFileSync(path.join(bt, 'aapt2'), '#!/bin/sh\n');

  const winTools = resolveAndroidTools({ platform: 'win32', sdkRoot: mockSdk });
  assert.equal(path.basename(winTools.apksigner), 'apksigner.jar');
  assert.equal(path.basename(winTools.aapt2), 'aapt2.exe');

  const linuxTools = resolveAndroidTools({ platform: 'linux', sdkRoot: mockSdk });
  assert.equal(path.basename(linuxTools.apksigner), 'apksigner');
  assert.equal(path.basename(linuxTools.aapt2), 'aapt2');

  const macTools = resolveAndroidTools({ platform: 'darwin', sdkRoot: mockSdk });
  assert.equal(path.basename(macTools.apksigner), 'apksigner');
  assert.equal(path.basename(macTools.aapt2), 'aapt2');
});

test('12. Missing Android SDK or missing apksigner produces clear diagnostics', (t) => {
  const emptySdk = fs.mkdtempSync(path.join(os.tmpdir(), 'nexora-empty-sdk-'));
  t.after(() => fs.rmSync(emptySdk, { recursive: true, force: true }));

  assert.throws(
    () => resolveAndroidTools({ platform: 'win32', sdkRoot: path.join(emptySdk, 'nonexistent'), env: {} }),
    /Android SDK not found/,
  );

  const bt = path.join(emptySdk, 'build-tools', '36.0.0');
  fs.mkdirSync(bt, { recursive: true });
  assert.throws(
    () => resolveAndroidTools({ platform: 'win32', sdkRoot: emptySdk }),
    /Missing apksigner .*apksigner\.jar/,
  );
});

test('13. Process exit-code handling propagates tool failure cleanly', (t) => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'nexora-tool-rc-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const isWin = process.platform === 'win32';

  assert.throws(
    () => runAndroidTool(process.execPath, ['-e', 'process.stderr.write("simulated failure\\n"); process.exit(7)'], {
      platform: isWin ? 'win32' : 'linux',
    }),
    (err) => err.exitCode === 7 && /exited with status 7/.test(err.message),
  );
});

test('14. Custom non-"upload" alias release APK/AAB verification PASSES', (t) => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'nexora-custom-alias-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const pass = 'CustomAliasPass!55';
  const ksCustom = createEphemeralKeystore(dir, 'custom.p12', {
    alias: 'nexora_prod_key',
    storePass: pass,
    keyPass: pass,
    dname: 'CN=NexOra Custom Alias,O=NexOra,C=US',
  });
  const customApk = signApk(f.unsignedReleaseApk, path.join(dir, 'custom-release.apk'), {
    ksPath: ksCustom,
    alias: 'nexora_prod_key',
    storePass: pass,
    keyPass: pass,
  });
  const res = runVerifier(
    [
      '--apk', customApk,
      '--mapping', f.validMapping,
      '--keystore', ksCustom,
      '--alias', 'nexora_prod_key',
      '--checksums', path.join(dir, 'checksums.sha256'),
    ],
    { storePass: pass },
  );
  assert.equal(res.status, 0, res.stderr);
  assert.match(res.stdout, /RELEASE_SIGNING_STATUS=RELEASE_SIGNING_VERIFIED/);
});

test('15. Unsigned APK FAILS clearly', () => {
  const res = runVerifier([
    '--apk', f.unsignedReleaseApk,
    '--mapping', f.validMapping,
    '--keystore', f.ksA,
    '--alias', 'upload',
    '--checksums', f.checksums,
  ], { storePass: f.storePassA });
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /RELEASE_SIGNING_NOT_CONFIGURED: APK is unsigned or failed signature verification/);
});

test('16. Debuggable APK rejected on release check without --allow-debug', () => {
  const signedDebuggableWithRelKey = signApk(
    f.unsignedDebugApk,
    path.join(f.dir, 'signed-debuggable-release.apk'),
    {
      ksPath: f.ksA,
      alias: 'upload',
      storePass: f.storePassA,
      keyPass: f.storePassA,
    },
  );
  const res = runVerifier([
    '--apk', signedDebuggableWithRelKey,
    '--mapping', f.validMapping,
    '--keystore', f.ksA,
    '--alias', 'upload',
    '--checksums', f.checksums,
  ], { storePass: f.storePassA });
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /Release APK must NOT have android:debuggable enabled/);
});

test('17. APK containing bundled .env or .keystore secret file FAILS verification', (t) => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'nexora-secret-apk-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const tainted = path.join(dir, 'tainted-unsigned.apk');
  fs.copyFileSync(f.unsignedReleaseApk, tainted);
  fs.writeFileSync(path.join(dir, '.env'), 'STORE_PASSWORD=leaked\n');
  if (process.platform === 'win32') {
    execFileSync('jar', ['--update', '--file', tainted, '.env'], { cwd: dir });
  } else {
    execFileSync('zip', ['-q', tainted, '.env'], { cwd: dir });
  }
  const signedTainted = signApk(tainted, path.join(dir, 'tainted-signed.apk'), {
    ksPath: f.ksA,
    alias: 'upload',
    storePass: f.storePassA,
    keyPass: f.storePassA,
  });
  const res = runVerifier([
    '--apk', signedTainted,
    '--mapping', f.validMapping,
    '--keystore', f.ksA,
    '--alias', 'upload',
    '--checksums', path.join(dir, 'checksums.sha256'),
  ], { storePass: f.storePassA });
  assert.notEqual(res.status, 0);
  assert.match(res.stderr, /Sensitive file extension packaged inside/);
});

test('18. Large signed AAB (>64KB jarsigner -verbose output) verifies cleanly without Broken pipe', (t) => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'nexora-large-aab-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const srcDir = path.join(dir, 'aab-src');
  const resDir = path.join(srcDir, 'base', 'res', 'drawable');
  fs.mkdirSync(path.join(srcDir, 'base', 'manifest'), { recursive: true });
  fs.mkdirSync(resDir, { recursive: true });
  fs.writeFileSync(path.join(srcDir, 'BundleConfig.pb'), 'dummy-bundle-config');
  fs.writeFileSync(path.join(srcDir, 'base', 'manifest', 'AndroidManifest.xml'), 'dummy-manifest');
  // Create enough entries so `jarsigner -verify -verbose` exceeds the 64KB Linux pipe buffer
  for (let i = 0; i < 1200; i += 1) {
    fs.writeFileSync(
      path.join(resDir, `nexora_large_archive_entry_padding_${String(i).padStart(4, '0')}.xml`),
      '<x/>',
    );
  }
  const aabPath = path.join(dir, 'large-release.aab');
  if (process.platform === 'win32') {
    execFileSync('jar', ['--create', '--file', aabPath, 'BundleConfig.pb', 'base'], { cwd: srcDir });
  } else {
    execFileSync('zip', ['-qr', aabPath, 'BundleConfig.pb', 'base'], { cwd: srcDir });
  }
  execFileSync('jarsigner', [
    '-keystore', f.ksA,
    '-storepass', f.storePassA,
    '-keypass', f.storePassA,
    aabPath,
    'upload',
  ]);
  const res = runVerifier([
    '--aab', aabPath,
    '--mapping', f.validMapping,
    '--keystore', f.ksA,
    '--alias', 'upload',
    '--checksums', path.join(dir, 'checksums.sha256'),
  ], { storePass: f.storePassA });
  assert.equal(res.status, 0, res.stderr);
  assert.equal(/Broken pipe/i.test(res.stderr), false, res.stderr);
  assert.match(res.stdout, /AAB signer certificate SHA-256:/);
  assert.match(res.stdout, /RELEASE_SIGNING_STATUS=RELEASE_SIGNING_VERIFIED/);
});

test('19. Large signed AAB containing a .keystore secret still FAILS secret scan without Broken pipe', (t) => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'nexora-large-secret-aab-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const srcDir = path.join(dir, 'aab-src');
  const resDir = path.join(srcDir, 'base', 'res', 'drawable');
  fs.mkdirSync(path.join(srcDir, 'base', 'manifest'), { recursive: true });
  fs.mkdirSync(resDir, { recursive: true });
  fs.writeFileSync(path.join(srcDir, 'BundleConfig.pb'), 'dummy-bundle-config');
  fs.writeFileSync(path.join(srcDir, 'base', 'manifest', 'AndroidManifest.xml'), 'dummy-manifest');
  // Place secret near the beginning so early-exit grep would trigger SIGPIPE if piped
  fs.writeFileSync(path.join(srcDir, 'base', 'leaked.keystore'), 'fake');
  for (let i = 0; i < 1200; i += 1) {
    fs.writeFileSync(
      path.join(resDir, `nexora_large_archive_entry_padding_${String(i).padStart(4, '0')}.xml`),
      '<x/>',
    );
  }
  const aabPath = path.join(dir, 'large-tainted.aab');
  if (process.platform === 'win32') {
    execFileSync('jar', ['--create', '--file', aabPath, 'BundleConfig.pb', 'base'], { cwd: srcDir });
  } else {
    execFileSync('zip', ['-qr', aabPath, 'BundleConfig.pb', 'base'], { cwd: srcDir });
  }
  execFileSync('jarsigner', [
    '-keystore', f.ksA,
    '-storepass', f.storePassA,
    '-keypass', f.storePassA,
    aabPath,
    'upload',
  ]);
  const res = runVerifier([
    '--aab', aabPath,
    '--mapping', f.validMapping,
    '--keystore', f.ksA,
    '--alias', 'upload',
    '--checksums', path.join(dir, 'checksums.sha256'),
  ], { storePass: f.storePassA });
  assert.notEqual(res.status, 0);
  assert.equal(/Broken pipe/i.test(res.stderr), false, res.stderr);
  assert.match(res.stderr, /Sensitive file extension packaged inside/);
});
