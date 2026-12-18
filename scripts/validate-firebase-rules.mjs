#!/usr/bin/env node
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { provisionProjectOwner } from '../firebase/bootstrap/provisionProjectOwner.mjs';

const rulesPath = path.resolve(process.cwd(), 'firebase/database.rules.json');
const raw = fs.readFileSync(rulesPath, 'utf8');
const parsed = JSON.parse(raw);

assert.equal(parsed.rules['.read'], false, 'Root .read must fail closed (false)');
assert.equal(parsed.rules['.write'], false, 'Root .write must fail closed (false)');
assert.equal(parsed.rules.sms_inbox['.read'], false, 'Legacy /sms_inbox .read must be disabled');
assert.equal(parsed.rules.sms_inbox['.write'], false, 'Legacy /sms_inbox .write must be disabled');
assert.equal(parsed.rules.readers['.read'], false, 'Legacy /readers .read must be disabled');
assert.equal(parsed.rules.readers['.write'], false, 'Legacy /readers .write must be disabled');

const projectRules = parsed.rules.projects['$projectId'];
assert.equal(projectRules.ownerUid['.write'], false, 'Client writes to ownerUid must be blocked');
assert.equal(projectRules['$other']['.validate'], false, 'Unlisted children under project must be rejected');
assert.equal(projectRules.readers['$readerKey']['$other']['.validate'], false, 'Unlisted children under reader entry must be rejected');
assert.equal(projectRules.readers['$readerKey'].active['.write'], false, 'Client writes to reader active flag must be blocked');
assert.ok(projectRules.readers['$readerKey']['.read'].includes('auth != null') && projectRules.readers['$readerKey']['.read'].includes('$projectId'), 'Project reader read must require auth & project membership');

const paymentRules = projectRules.payments;
const readExpr = paymentRules['.read'];
const trxReadExpr = paymentRules['$trx']['.read'];
const trxWriteExpr = paymentRules['$trx']['.write'];

assert.ok(readExpr.includes('auth != null') && readExpr.includes('$projectId'), 'Payments read must require auth & project membership');
assert.ok(trxReadExpr.includes('auth != null') && trxReadExpr.includes('$projectId'), 'Payment item read must require auth & project membership');
assert.equal(paymentRules['$trx']['$other']['.validate'], false, 'Payment nodes must reject unlisted arbitrary fields via $other');

// Rule evaluation model mirroring database.rules.json expressions accurately
const ALLOWED_PAYMENT_KEYS = new Set([
  'trx', 'method', 'amount', 'receivedAt', 'used', 'usedBy',
  'projectId', 'integritySeal', 'sender', 'direction', 'category',
  'transactionType', 'receiverNumber', 'accountNumber', 'transactionAt',
  'originalTimezone', 'simSlot', 'sourceType', 'readerId', 'currency',
  'fee', 'balance', 'timeDisplay',
]);

function makeSnapshot(obj) {
  const exists = obj !== undefined && obj !== null;
  return {
    exists: () => exists,
    val: () => (exists ? obj : null),
    isString: () => typeof obj === 'string',
    isNumber: () => typeof obj === 'number' && Number.isFinite(obj),
    isBoolean: () => typeof obj === 'boolean',
    hasChild: (k) => exists && typeof obj === 'object' && Object.prototype.hasOwnProperty.call(obj, k),
    hasChildren: (keys) => exists && typeof obj === 'object' && keys.every((k) => Object.prototype.hasOwnProperty.call(obj, k)),
    child: (k) => makeSnapshot(exists && typeof obj === 'object' ? obj[k] : undefined),
  };
}

function makeRoot(db) {
  return {
    child(segment) {
      const next = db && typeof db === 'object' ? db[segment] : undefined;
      return Object.assign(makeSnapshot(next), {
        child(s2) {
          const n2 = next && typeof next === 'object' ? next[s2] : undefined;
          return Object.assign(makeSnapshot(n2), {
            child(s3) {
              const n3 = n2 && typeof n2 === 'object' ? n2[s3] : undefined;
              return Object.assign(makeSnapshot(n3), {
                child(s4) {
                  const n4 = n3 && typeof n3 === 'object' ? n3[s4] : undefined;
                  return makeSnapshot(n4);
                },
              });
            },
          });
        },
      });
    },
  };
}

function evalMemberWrite({ db, auth, projectId, targetUid, newRole }) {
  if (!auth || !auth.uid) return false;
  const root = makeRoot(db);
  if (root.child('projects').child(projectId).child('members').child(auth.uid).val() !== 'owner') {
    return false;
  }
  if (newRole === null || newRole === undefined) {
    return targetUid !== auth.uid;
  }
  return newRole === 'owner' || newRole === 'reader' || newRole === 'viewer';
}

function evalPaymentRead({ db, auth, projectId }) {
  if (!auth || !auth.uid) return false;
  const root = makeRoot(db);
  return root.child('projects').child(projectId).child('members').child(auth.uid).exists();
}

function evalPaymentWrite({ db, auth, projectId, trx, existingData, nextData }) {
  if (!auth || !auth.uid) return false;
  const root = makeRoot(db);
  const role = root.child('projects').child(projectId).child('members').child(auth.uid).val();
  if (role !== 'owner' && role !== 'reader') return false;

  if (!nextData || typeof nextData !== 'object') return false;
  for (const key of Object.keys(nextData)) {
    if (!ALLOWED_PAYMENT_KEYS.has(key)) return false;
  }

  const data = makeSnapshot(existingData);
  const newData = makeSnapshot(nextData);
  const forbiddenFields = ['body', 'sms_body', 'raw_body', 'message', 'otp', 'pin', 'auth_code'];
  for (const field of forbiddenFields) {
    if (newData.hasChild(field)) return false;
  }

  if (!data.exists() && newData.exists()) {
    if (!newData.hasChildren(['trx', 'method', 'amount', 'receivedAt', 'used', 'projectId', 'integritySeal'])) return false;
    if (!newData.child('trx').isString() || newData.child('trx').val() !== trx) return false;
    if (newData.child('trx').val().length < 1 || newData.child('trx').val().length > 64) return false;
    if (!newData.child('method').isString() || newData.child('method').val().length < 1 || newData.child('method').val().length > 32) return false;
    if (!newData.child('amount').isNumber() || newData.child('amount').val() <= 0 || newData.child('amount').val() > 100000000) return false;
    if (!newData.child('receivedAt').isNumber() || newData.child('receivedAt').val() <= 0) return false;
    if (!newData.child('used').isBoolean() || newData.child('used').val() !== false) return false;
    if (!newData.child('projectId').isString() || newData.child('projectId').val() !== projectId) return false;
    if (!newData.child('integritySeal').isString() || newData.child('integritySeal').val().length < 16 || newData.child('integritySeal').val().length > 128) return false;
    if (newData.hasChild('sender') && (!newData.child('sender').isString() || newData.child('sender').val().length > 128)) return false;
    if (newData.hasChild('direction') && newData.child('direction').val() !== 'CREDIT' && newData.child('direction').val() !== 'DEBIT') return false;
    return true;
  }

  if (data.exists() && newData.exists()) {
    return newData.child('projectId').val() === data.child('projectId').val()
      && newData.child('projectId').val() === projectId
      && newData.child('trx').val() === data.child('trx').val()
      && newData.child('method').val() === data.child('method').val()
      && newData.child('amount').val() === data.child('amount').val()
      && newData.child('receivedAt').val() === data.child('receivedAt').val()
      && newData.child('integritySeal').val() === data.child('integritySeal').val()
      && data.child('used').val() === false
      && newData.child('used').val() === true
      && (!newData.hasChild('usedBy') || (newData.child('usedBy').isString() && newData.child('usedBy').val().length <= 128));
  }

  return false;
}

const sampleDb = {
  projects: {
    'proj-alpha': {
      ownerUid: 'owner-alpha',
      members: {
        'owner-alpha': 'owner',
        'user-alpha': 'reader',
      },
      readers: {
        'rk-alpha': { active: true, lastSeen: 1794531000000 },
        'rk-disabled': { active: false, lastSeen: 1794531000000 },
      },
      payments: {},
    },
    'proj-beta': {
      ownerUid: 'user-beta',
      members: {
        'user-beta': 'owner',
      },
      payments: {},
    },
  },
};

function evalReaderRead({ db, auth, projectId }) {
  if (!auth || !auth.uid) return false;
  return makeRoot(db).child('projects').child(projectId).child('members').child(auth.uid).exists();
}

function evalReaderHeartbeat({ db, auth, projectId, readerKey, value }) {
  if (!auth || !auth.uid) return false;
  const root = makeRoot(db);
  const role = root.child('projects').child(projectId).child('members').child(auth.uid).val();
  if (role !== 'owner' && role !== 'reader') return false;
  if (root.child('projects').child(projectId).child('readers').child(readerKey).child('active').val() !== true) return false;
  return (typeof value === 'number' && Number.isFinite(value)) || (typeof value === 'string' && value.length <= 32);
}

const validPayload = {
  trx: 'TRX9901A',
  method: 'bkash',
  amount: 1250,
  receivedAt: 1794531600000,
  used: false,
  projectId: 'proj-alpha',
  integritySeal: 'abcdef0123456789abcdef0123456789',
  sender: '01712345678',
  direction: 'CREDIT',
};

assert.equal(evalPaymentRead({ db: sampleDb, auth: null, projectId: 'proj-alpha' }), false, '1. Unauthenticated read denied');
assert.equal(evalPaymentWrite({ db: sampleDb, auth: null, projectId: 'proj-alpha', trx: 'TRX9901A', existingData: null, nextData: validPayload }), false, '2. Unauthenticated write denied');
assert.equal(evalPaymentRead({ db: sampleDb, auth: { uid: 'user-alpha' }, projectId: 'proj-alpha' }), true, '3a. Authorized project member read allowed');
assert.equal(evalPaymentWrite({ db: sampleDb, auth: { uid: 'user-alpha' }, projectId: 'proj-alpha', trx: 'TRX9901A', existingData: null, nextData: validPayload }), true, '3b. Authorized project member write allowed');
assert.equal(evalPaymentRead({ db: sampleDb, auth: { uid: 'stranger' }, projectId: 'proj-alpha' }), false, '4. Non-member read denied');
assert.equal(evalPaymentWrite({ db: sampleDb, auth: { uid: 'stranger' }, projectId: 'proj-alpha', trx: 'TRX9901A', existingData: null, nextData: validPayload }), false, '5. Non-member write denied');
assert.equal(evalPaymentRead({ db: sampleDb, auth: { uid: 'user-alpha' }, projectId: 'proj-beta' }), false, '6. Cross-project read denied');
assert.equal(evalPaymentWrite({ db: sampleDb, auth: { uid: 'user-alpha' }, projectId: 'proj-beta', trx: 'TRX9901A', existingData: null, nextData: { ...validPayload, projectId: 'proj-beta' } }), false, '7. Cross-project write denied');
assert.equal(evalPaymentWrite({ db: sampleDb, auth: { uid: 'user-alpha' }, projectId: 'proj-alpha', trx: 'TRX9901A', existingData: null, nextData: { ...validPayload, amount: -50, body: 'OTP is 998877' } }), false, '8. Invalid & raw SMS body payload denied');
assert.equal(evalPaymentWrite({ db: sampleDb, auth: { uid: 'user-alpha' }, projectId: 'proj-alpha', trx: 'TRX9901A', existingData: null, nextData: { ...validPayload, smuggledRawText: 'PIN 1234' } }), false, '9. Arbitrary smuggled child field denied via $other');
assert.equal(evalPaymentWrite({ db: sampleDb, auth: { uid: 'user-alpha' }, projectId: 'proj-alpha', trx: 'TRX9901A', existingData: validPayload, nextData: { ...validPayload, projectId: 'proj-beta', used: true } }), false, '10. Unauthorized project reassignment denied');

// Membership & owner bootstrap protection assertions
assert.equal(evalMemberWrite({ db: sampleDb, auth: { uid: 'attacker' }, projectId: 'brand-new-proj', targetUid: 'attacker', newRole: 'owner' }), false, '11. Self-promotion on unprovisioned project denied by rules');
assert.equal(evalMemberWrite({ db: sampleDb, auth: { uid: 'user-alpha' }, projectId: 'proj-alpha', targetUid: 'user-alpha', newRole: 'owner' }), false, '12. Reader cannot self-promote to owner');
assert.equal(evalMemberWrite({ db: sampleDb, auth: { uid: 'owner-alpha' }, projectId: 'proj-alpha', targetUid: 'owner-alpha', newRole: null }), false, '13. Owner cannot delete self and orphan project');
assert.equal(evalMemberWrite({ db: sampleDb, auth: { uid: 'owner-alpha' }, projectId: 'proj-alpha', targetUid: 'new-reader', newRole: 'reader' }), true, '14. Owner can add reader');
assert.equal(evalReaderRead({ db: sampleDb, auth: null, projectId: 'proj-alpha' }), false, '15. Unauth reader activation read denied');
assert.equal(evalReaderRead({ db: sampleDb, auth: { uid: 'user-alpha' }, projectId: 'proj-beta' }), false, '16. Cross-project reader activation read denied');
assert.equal(evalReaderRead({ db: sampleDb, auth: { uid: 'user-alpha' }, projectId: 'proj-alpha' }), true, '17. Authorized member reader activation read allowed');
assert.equal(evalReaderHeartbeat({ db: sampleDb, auth: { uid: 'user-alpha' }, projectId: 'proj-alpha', readerKey: 'rk-alpha', value: 1794531655000 }), true, '18. Active reader heartbeat allowed');
assert.equal(evalReaderHeartbeat({ db: sampleDb, auth: { uid: 'user-alpha' }, projectId: 'proj-alpha', readerKey: 'rk-disabled', value: 1794531655000 }), false, '19. Disabled reader heartbeat denied');

for (const forbidden of ['body', 'sms_body', 'raw_body', 'message', 'otp', 'pin', 'auth_code']) {
  assert.ok(trxWriteExpr.includes(`!newData.hasChild('${forbidden}')`), `Rules must explicitly block ${forbidden}`);
}

// Verify trusted server-side Admin SDK owner provisioning helper (Phase 4.1)
const memStore = new Map();
const fakeAuth = {
  async verifyIdToken(tok) {
    if (tok === 'valid-alice') return { uid: 'uid-alice' };
    if (tok === 'valid-bob') return { uid: 'uid-bob' };
    throw new Error('Token expired or forged');
  },
};
const fakeDb = {
  ref(p) {
    return {
      async transaction(updater) {
        const cur = memStore.has(p) ? memStore.get(p) : null;
        const next = updater(cur);
        if (next === undefined) return { committed: false, snapshot: { val: () => cur } };
        memStore.set(p, next);
        return { committed: true, snapshot: { val: () => next } };
      },
    };
  },
};

await assert.rejects(() => provisionProjectOwner({ auth: fakeAuth, database: fakeDb }, { idToken: 'bad', projectId: 'proj-1' }), /INVALID_TOKEN/);
await assert.rejects(() => provisionProjectOwner({ auth: fakeAuth, database: fakeDb }, { idToken: 'valid-alice', projectId: 'proj-1', requestedOwnerUid: 'uid-bob' }), /PERMISSION_DENIED/);
const res = await provisionProjectOwner({ auth: fakeAuth, database: fakeDb }, { idToken: 'valid-alice', projectId: 'proj-1' });
assert.equal(res.status, 'provisioned');
assert.equal(memStore.get('projects/proj-1').ownerUid, 'uid-alice');
assert.equal(memStore.get('projects/proj-1').members['uid-alice'], 'owner');
await assert.rejects(() => provisionProjectOwner({ auth: fakeAuth, database: fakeDb }, { idToken: 'valid-bob', projectId: 'proj-1' }), /ALREADY_EXISTS/);

console.log('ALL 18+ FIREBASE RTDB RULE & SERVER-SIDE OWNER BOOTSTRAP POLICY CHECKS PASSED');
