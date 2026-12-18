#!/usr/bin/env node
/**
 * NexOra — Live Firebase Realtime Database Emulator Rules Verification Suite
 *
 * Runs against the genuine Firebase Database Emulator loaded with `firebase/database.rules.json`
 * via `firebase emulators:exec --only database --config firebase/firebase.json --project demo-nexora "node scripts/test-firebase-emulator.mjs"`.
 */
import assert from 'node:assert/strict';

const EMU_HOST = process.env.FIREBASE_DATABASE_EMULATOR_HOST || '127.0.0.1:9000';
const BASE_URL = EMU_HOST.startsWith('http') ? EMU_HOST : `http://${EMU_HOST}`;
const NS = 'demo-nexora-default-rtdb';

function b64url(obj) {
  return Buffer.from(JSON.stringify(obj), 'utf8').toString('base64url');
}

function makeEmulatorUserJwt(uid) {
  const nowSec = Math.floor(Date.now() / 1000);
  const header = b64url({ alg: 'none', typ: 'JWT' });
  const payload = b64url({
    iss: 'https://securetoken.google.com/demo-nexora',
    aud: 'demo-nexora',
    auth_time: nowSec,
    user_id: uid,
    sub: uid,
    iat: nowSec,
    exp: nowSec + 3600,
    firebase: { sign_in_provider: 'custom' },
  });
  return `${header}.${payload}.`;
}

async function rtdbRequest({ path, method = 'GET', authToken = null, admin = false, body = undefined }) {
  const params = new URLSearchParams();
  if (NS) params.set('ns', NS);
  if (admin) {
    params.set('access_token', 'owner');
  } else if (authToken) {
    params.set('auth', authToken);
  }
  const cleanPath = !path || path === '/' ? '/' : (path.startsWith('/') ? path : `/${path}`);
  const url = `${BASE_URL}${cleanPath}.json?${params.toString()}`;
  const res = await fetch(url, {
    method,
    headers: { 'Content-Type': 'application/json' },
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  let json = null;
  try {
    json = JSON.parse(text);
  } catch {
    json = text;
  }
  return { status: res.status, ok: res.ok, body: json };
}

const aliceJwt = makeEmulatorUserJwt('uid-alice-owner');
const readerJwt = makeEmulatorUserJwt('uid-alpha-reader');
const viewerJwt = makeEmulatorUserJwt('uid-alpha-viewer');
const bobJwt = makeEmulatorUserJwt('uid-bob-beta');
const strangerJwt = makeEmulatorUserJwt('uid-stranger');

// Stage 1: Emulator connectivity verification
try {
  const probe = await rtdbRequest({ path: '/.settings/rules', method: 'GET', admin: true });
  if (probe.status !== 200) {
    throw new Error(`Unexpected rules endpoint status ${probe.status}`);
  }
} catch (err) {
  console.error(`DIAGNOSTIC_STAGE=EMULATOR_STARTUP_OR_CONNECTIVITY_FAILURE: ${err?.message || err}`);
  process.exit(11);
}

// Stage 2: Authentication fixture & Admin SDK seeding verification (never prints JWT values)
try {
  const seedRes = await rtdbRequest({
    path: '',
    method: 'PUT',
    admin: true,
    body: {
      projects: {
        'proj-alpha': {
          ownerUid: 'uid-alice-owner',
          members: {
            'uid-alice-owner': 'owner',
            'uid-alpha-reader': 'reader',
            'uid-alpha-viewer': 'viewer',
          },
          readers: {
            'rk-alpha': { active: true, lastSeen: 1794531000000 },
            'rk-alpha-disabled': { active: false, lastSeen: 1794531000000 },
          },
          payments: {},
        },
        'proj-beta': {
          ownerUid: 'uid-bob-beta',
          members: {
            'uid-bob-beta': 'owner',
          },
          payments: {},
        },
      },
    },
  });
  assert.equal(seedRes.status, 200, `Admin seed returned HTTP ${seedRes.status}`);
  const verifyAuth = await rtdbRequest({ path: '/projects/proj-alpha/ownerUid', method: 'GET', authToken: aliceJwt });
  assert.equal(verifyAuth.status, 200, `Owner JWT fixture verification returned HTTP ${verifyAuth.status}`);
} catch (err) {
  console.error(`DIAGNOSTIC_STAGE=AUTHENTICATION_FIXTURE_FAILURE: ${err?.message || err}`);
  process.exit(12);
}

const validPayment = {
  trx: 'TRXEMU9901',
  method: 'bkash',
  amount: 1250,
  receivedAt: 1794531600000,
  used: false,
  projectId: 'proj-alpha',
  integritySeal: 'abcdef0123456789abcdef0123456789',
  sender: '01712345678',
  direction: 'CREDIT',
};

try {
  // 1. Unauthenticated read & write denied across root, legacy, and project paths
  assert.equal((await rtdbRequest({ path: '', method: 'GET' })).status, 401, 'Root unauth read denied');
  assert.equal((await rtdbRequest({ path: '', method: 'PUT', authToken: aliceJwt, body: { rogue: true } })).status, 401, 'Root auth write denied');
  assert.equal((await rtdbRequest({ path: '/projects/proj-alpha/payments', method: 'GET' })).status, 401, 'Payments unauth read denied');
  assert.equal((await rtdbRequest({ path: '/projects/proj-alpha/payments/TRXEMU9901', method: 'PUT', body: validPayment })).status, 401, 'Payments unauth write denied');
  assert.equal((await rtdbRequest({ path: '/sms_inbox/test', method: 'PUT', authToken: aliceJwt, body: { trx: 'X' } })).status, 401, 'Legacy /sms_inbox write denied even for auth');
  assert.equal((await rtdbRequest({ path: '/readers/rk-1', method: 'GET', authToken: aliceJwt })).status, 401, 'Legacy /readers read denied');

  // 2. Stranger (non-member) read & write denied
  assert.equal((await rtdbRequest({ path: '/projects/proj-alpha/payments', method: 'GET', authToken: strangerJwt })).status, 401, 'Non-member read denied');
  assert.equal((await rtdbRequest({ path: '/projects/proj-alpha/payments/TRXEMU9901', method: 'PUT', authToken: strangerJwt, body: validPayment })).status, 401, 'Non-member write denied');

  // 3. Initial unprovisioned project owner self-bootstrap & ownerUid / unlisted path write blocked
  assert.equal(
    (await rtdbRequest({ path: '/projects/proj-unprovisioned/members/uid-stranger', method: 'PUT', authToken: strangerJwt, body: 'owner' })).status,
    401,
    'Client cannot self-bootstrap owner on unprovisioned project',
  );
  assert.equal(
    (await rtdbRequest({ path: '/projects/proj-alpha/ownerUid', method: 'PUT', authToken: readerJwt, body: 'uid-alpha-reader' })).status,
    401,
    'Client cannot overwrite authoritative ownerUid',
  );
  assert.equal(
    (await rtdbRequest({ path: '/projects/proj-alpha/unlistedChild', method: 'PUT', authToken: aliceJwt, body: 'blocked' })).status,
    401,
    'Unlisted child under project rejected',
  );

  // 4. Valid project owner & reader write allowed; viewer write denied; reader cannot self-promote or activate reader
  assert.equal((await rtdbRequest({ path: '/projects/proj-alpha/payments/TRXEMU9901', method: 'PUT', authToken: readerJwt, body: validPayment })).status, 200, 'Reader payment create allowed');
  assert.equal((await rtdbRequest({ path: '/projects/proj-alpha/payments/TRXEMU_DEBIT', method: 'PUT', authToken: readerJwt, body: { ...validPayment, trx: 'TRXEMU_DEBIT', direction: 'DEBIT', transactionType: 'SEND_MONEY', sourceType: 'SMS' } })).status, 200, 'Verified DEBIT payment create allowed');
  assert.equal((await rtdbRequest({ path: '/projects/proj-alpha/payments/TRXEMU9902', method: 'PUT', authToken: viewerJwt, body: { ...validPayment, trx: 'TRXEMU9902' } })).status, 401, 'Viewer payment write denied');
  assert.equal((await rtdbRequest({ path: '/projects/proj-alpha/payments', method: 'GET', authToken: viewerJwt })).status, 200, 'Viewer read allowed');
  assert.equal((await rtdbRequest({ path: '/projects/proj-alpha/payments', method: 'GET', authToken: aliceJwt })).status, 200, 'Owner read allowed');
  assert.equal((await rtdbRequest({ path: '/projects/proj-alpha/members/uid-alpha-reader', method: 'PUT', authToken: readerJwt, body: 'owner' })).status, 401, 'Reader cannot escalate self to owner');
  assert.equal((await rtdbRequest({ path: '/projects/proj-alpha/readers/rk-alpha/active', method: 'PUT', authToken: aliceJwt, body: false })).status, 401, 'Client cannot modify server-controlled active flag');
  assert.equal((await rtdbRequest({ path: '/projects/proj-alpha/readers/rk-alpha/lastSeen', method: 'PUT', authToken: readerJwt, body: 1794531655000 })).status, 200, 'Active reader can update lastSeen');
  assert.equal((await rtdbRequest({ path: '/projects/proj-alpha/members/uid-alice-owner', method: 'DELETE', authToken: aliceJwt })).status, 401, 'Owner cannot delete self and orphan project');

  // 4b. Firebase Reader Activation Contract checks (/projects/$projectId/readers/$readerKey vs legacy /readers)
  const activeReaderRes = await rtdbRequest({ path: '/projects/proj-alpha/readers/rk-alpha', method: 'GET', authToken: readerJwt });
  assert.equal(activeReaderRes.status, 200, 'Authorized project reader activation read allowed');
  assert.equal(activeReaderRes.body?.active, true, 'Active reader status readable by project member');

  const disabledReaderRes = await rtdbRequest({ path: '/projects/proj-alpha/readers/rk-alpha-disabled', method: 'GET', authToken: aliceJwt });
  assert.equal(disabledReaderRes.status, 200, 'Authorized owner can inspect disabled reader status');
  assert.equal(disabledReaderRes.body?.active, false, 'Disabled reader reports active=false');

  assert.equal(
    (await rtdbRequest({ path: '/projects/proj-alpha/readers/rk-alpha-disabled/lastSeen', method: 'PUT', authToken: readerJwt, body: 1794531655000 })).status,
    401,
    'Disabled reader cannot send heartbeat lastSeen',
  );
  assert.equal(
    (await rtdbRequest({ path: '/projects/proj-alpha/readers/rk-alpha-disabled/active', method: 'PUT', authToken: aliceJwt, body: true })).status,
    401,
    'Client cannot self-activate disabled reader',
  );
  assert.equal(
    (await rtdbRequest({ path: '/projects/proj-alpha/readers/rk-alpha', method: 'GET' })).status,
    401,
    'Unauthenticated project-scoped reader activation read denied',
  );
  assert.equal(
    (await rtdbRequest({ path: '/projects/proj-alpha/readers/rk-alpha', method: 'GET', authToken: strangerJwt })).status,
    401,
    'Non-member reader activation read denied',
  );
  assert.equal(
    (await rtdbRequest({ path: '/projects/proj-alpha/readers/rk-alpha', method: 'GET', authToken: bobJwt })).status,
    401,
    'Cross-project reader activation read denied',
  );
  assert.equal(
    (await rtdbRequest({ path: '/readers/rk-alpha', method: 'GET' })).status,
    401,
    'Legacy unauthenticated /readers read denied',
  );
  assert.equal(
    (await rtdbRequest({ path: '/readers/rk-alpha', method: 'PUT', authToken: aliceJwt, body: { active: true } })).status,
    401,
    'Legacy /readers write denied even for authenticated owner',
  );

  // 5. Cross-project read & write denied (Bob cannot access Alpha; projectId mismatch rejected)
  assert.equal((await rtdbRequest({ path: '/projects/proj-alpha/payments', method: 'GET', authToken: bobJwt })).status, 401, 'Cross-project read denied');
  assert.equal((await rtdbRequest({ path: '/projects/proj-alpha/payments/TRXEMU9903', method: 'PUT', authToken: bobJwt, body: { ...validPayment, trx: 'TRXEMU9903' } })).status, 401, 'Cross-project write denied');
  assert.equal(
    (await rtdbRequest({ path: '/projects/proj-alpha/payments/TRX_PID_MISMATCH', method: 'PUT', authToken: readerJwt, body: { ...validPayment, trx: 'TRX_PID_MISMATCH', projectId: 'proj-beta' } })).status,
    401,
    'Cross-project projectId payload mismatch denied',
  );

  // 6. Sensitive SMS body / OTP / PIN / unlisted fields rejected
  for (const badField of ['body', 'sms_body', 'raw_body', 'message', 'otp', 'pin', 'auth_code', 'smuggledExtra']) {
    const res = await rtdbRequest({
      path: `/projects/proj-alpha/payments/TRXBAD_${badField}`,
      method: 'PUT',
      authToken: readerJwt,
      body: { ...validPayment, trx: `TRXBAD_${badField}`, [badField]: 'Your OTP is 889900' },
    });
    assert.equal(res.status, 401, `Sensitive/unlisted field '${badField}' must be rejected by live RTDB rules`);
  }

  // 7. Invalid amount / initial used=true / immutable field overwrite rejected
  assert.equal(
    (await rtdbRequest({ path: '/projects/proj-alpha/payments/TRXNEG', method: 'PUT', authToken: readerJwt, body: { ...validPayment, trx: 'TRXNEG', amount: -10 } })).status,
    401,
    'Negative amount rejected',
  );
  assert.equal(
    (await rtdbRequest({ path: '/projects/proj-alpha/payments/TRXUSED', method: 'PUT', authToken: readerJwt, body: { ...validPayment, trx: 'TRXUSED', used: true } })).status,
    401,
    'Initial used=true rejected',
  );

  // 8. Monotonic used false -> true allowed; reverting true -> false or changing projectId/amount rejected
  assert.equal(
    (await rtdbRequest({ path: '/projects/proj-alpha/payments/TRXEMU9901', method: 'PUT', authToken: readerJwt, body: { ...validPayment, amount: 999999 } })).status,
    401,
    'Mutating existing amount rejected',
  );
  assert.equal(
    (await rtdbRequest({ path: '/projects/proj-alpha/payments/TRXEMU9901', method: 'PUT', authToken: readerJwt, body: { ...validPayment, used: true, usedBy: 'order-emu-1' } })).status,
    200,
    'Valid used false -> true transition allowed',
  );
  assert.equal(
    (await rtdbRequest({ path: '/projects/proj-alpha/payments/TRXEMU9901', method: 'PUT', authToken: readerJwt, body: { ...validPayment, used: false } })).status,
    401,
    'Reverting used true -> false rejected',
  );

  console.log('ALL LIVE FIREBASE RTDB EMULATOR RULES TESTS PASSED (42 ASSERTIONS)');
} catch (err) {
  console.error(`DIAGNOSTIC_STAGE=AUTHORIZATION_ASSERTION_FAILURE: ${err?.message || err}`);
  throw err;
}
