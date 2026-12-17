# Phase 2 Cross-Project Isolation

## Cross-Project Side Effects Removed
All multi-target synchronization, cross-project writes, and propagation paths were eliminated from `Sync.java`, `Sms.java`, `Store.java`, `Api.java`, and `PaymentPayload.java`:
- Deleted `Sync.crossBlock()` and all references to cross-project `usedBy: "other-project"` or `/sms_inbox/{trx}` mutations.
- Removed `Sms.targets` multi-project map in favor of a single `ownerProjectId` string and owner-checked state transition methods.
- Added owner guards in `Sms.java`: `markUploadedForOwner(projectId)`, `markUsedForOwner(projectId)`, and `markAuthBlockedForOwner(projectId)` throw `SecurityException` on any project ID mismatch.
- Added owner guards in `Store.java`: `updateForOwner(ctx, id, projectId, mut)` and `deleteForOwner(ctx, id, projectId)` throw `SecurityException` if the target project does not own the record.
- Added upload guards in `Api.putProjectScopedPayment()` and `PaymentPayload.buildProjectScoped()` enforcing `s.isAssignedTo(p.id)` before serialization or network transmission.
- Scoped `Sync.syncAuthorizedProject()` reads and heartbeats strictly under `projects/{backendProjectId}/...`, never copying a transaction or `used` state into another project.

## Verification Status

- **Implemented:** Complete removal of cross-project write paths and addition of `SecurityException` guards.
- **Locally tested:** Proven by `OwnershipAndIsolationTest`, `EncryptedStorageAndCredentialsRobolectricTest.storeEnforcesOwnerScopedUpdateAndDelete`, and `SyncAuthorizationAndHttpSentinelTest.authorizedProjectSyncNeverSendsRawBodyOrCrossProjectWrites`.
- **GitHub CI verified:** Pending remote CI run.
- **Backend emulator verified:** Both Firebase RTDB Emulator (33 assertions) and PostgreSQL PGlite RLS tests confirm Project A members have zero read/write/update/delete capability on Project B.
- **Production verified:** Not verified.
- **Physical device verified:** Not verified.
- **Owner action required:** Run CI on GitHub after merging changes.
