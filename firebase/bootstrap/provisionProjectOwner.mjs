/**
 * NexOra — Trusted Server-Side Firebase RTDB Project Owner Bootstrap
 *
 * SECURITY BOUNDARY:
 * - Runs strictly on a trusted server / Cloud Function using Firebase Admin SDK.
 * - NEVER bundle firebase-admin credentials into the Android app.
 * - Verifies caller's Firebase ID token before writing `/projects/$projectId/ownerUid`
 *   and `/projects/$projectId/members/$uid = "owner"` via an atomic transaction that fails
 *   closed if the project already has an owner.
 */

const SAFE_PROJECT_ID = /^[A-Za-z0-9_-]{3,64}$/;

/**
 * Verifies ID token and atomically provisions initial owner membership in Firebase RTDB.
 *
 * @param {object} deps
 * @param {object} deps.auth Firebase Admin Auth instance (must provide verifyIdToken)
 * @param {object} deps.database Firebase Admin Database instance (must provide ref)
 * @param {string} idToken Caller Firebase ID JWT (Bearer token)
 * @param {string} projectId Target project identifier
 * @param {string} [requestedOwnerUid] Optional assertion; rejected if it mismatches decoded token uid
 */
export async function provisionProjectOwner({ auth, database }, { idToken, projectId, requestedOwnerUid } = {}) {
  if (!auth || typeof auth.verifyIdToken !== 'function') {
    throw new Error('SERVER_CONFIG_ERROR: Trusted Firebase Admin Auth verifier is required');
  }
  if (!database || typeof database.ref !== 'function') {
    throw new Error('SERVER_CONFIG_ERROR: Trusted Firebase Admin Database client is required');
  }
  const cleanToken = typeof idToken === 'string' ? idToken.trim() : '';
  if (!cleanToken) {
    const err = new Error('UNAUTHENTICATED: Missing Firebase ID token');
    err.code = 'UNAUTHENTICATED';
    throw err;
  }

  let decoded;
  try {
    decoded = await auth.verifyIdToken(cleanToken, true);
  } catch (cause) {
    const err = new Error(`INVALID_TOKEN: Firebase ID token verification failed (${cause?.message || 'invalid'})`);
    err.code = 'INVALID_TOKEN';
    throw err;
  }

  const uid = decoded?.uid ? String(decoded.uid).trim() : '';
  if (!uid) {
    const err = new Error('UNAUTHENTICATED: Decoded token missing uid');
    err.code = 'UNAUTHENTICATED';
    throw err;
  }

  if (requestedOwnerUid && String(requestedOwnerUid).trim() !== uid) {
    const err = new Error('PERMISSION_DENIED: Caller cannot provision initial owner for another uid');
    err.code = 'PERMISSION_DENIED';
    throw err;
  }

  const cleanProjectId = typeof projectId === 'string' ? projectId.trim() : '';
  if (!SAFE_PROJECT_ID.test(cleanProjectId)) {
    const err = new Error('INVALID_ARGUMENT: projectId must be 3-64 alphanumeric/_/- characters');
    err.code = 'INVALID_ARGUMENT';
    throw err;
  }

  const projectRef = database.ref(`projects/${cleanProjectId}`);
  const txResult = await projectRef.transaction((currentData) => {
    if (currentData !== null && currentData !== undefined) {
      // Fail closed: project already provisioned; never overwrite or hijack ownership
      return undefined;
    }
    return {
      ownerUid: uid,
      members: {
        [uid]: 'owner',
      },
    };
  });

  if (!txResult.committed) {
    const err = new Error(`ALREADY_EXISTS: Project '${cleanProjectId}' already has an owner`);
    err.code = 'ALREADY_EXISTS';
    throw err;
  }

  return {
    status: 'provisioned',
    projectId: cleanProjectId,
    ownerUid: uid,
  };
}
