# Project Isolation Report — Strict Single-Project Ownership & Cross-Project Fail-Closed Enforcement

**Relevant Classes:** `ProjectRouter.java`, `Sms.java`, `Store.java`, `Sync.java`, `LocalCleanupManager.java`, `OwnershipAndIsolationTest.java`

---

## 1. Strict Single-Project Routing (`ProjectRouter`)

Every parsed payment SMS is evaluated against active, non-deleted projects using SIM slot (`1`, `2`, or `0` = Any) and provider filters (`bkash`, `nagad`, `rocket`):
- **Exactly `1` match:** `OwnershipState.ASSIGNED` with immutable `ownerProjectId`.
- **`0` matches:** `OwnershipState.UNASSIGNED` (retained locally, never uploaded).
- **`> 1` matches:** `OwnershipState.AMBIGUOUS` (sync paused fail-closed so no payment is ever double-attributed across projects).
- **Legacy migration:** Unverified multi-target records become `OwnershipState.LEGACY_UNVERIFIED` and never enter upload queues.

---

## 2. Per-Owner Mutation & Delete Isolation

- `Store.updateForOwner(...)` and `Store.deleteForOwner(...)` throw `SecurityException` if any caller attempts cross-project mutation.
- `Sync.syncAuthorizedProject(...)` iterates projects independently: revocation or failure of Project A never leaks credentials to Project B or writes Project A records to Project B's endpoint.
- Deleting a project records a Room tombstone (`ProjectTombstoneEntity`), revokes/quarantines its pending records (`Store.quarantineDeletedProject`), and prevents zombie re-uploads.
- Verified by `OwnershipAndIsolationTest` (`7/7` passed) and `EncryptedStorageAndCredentialsRobolectricTest` (`7/7` passed).
