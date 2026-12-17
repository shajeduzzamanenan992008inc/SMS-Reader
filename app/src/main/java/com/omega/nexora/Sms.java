package com.omega.nexora;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;

/**
 * Local SMS transaction record with strict single-project ownership.
 * Each SMS has at most one authoritative owner project, or no owner.
 */
public class Sms {

    public enum OwnershipState {
        ASSIGNED,
        UNASSIGNED,
        AMBIGUOUS,
        LEGACY_UNVERIFIED
    }

    public static final int SYNC_PENDING = 0;
    public static final int SYNC_UPLOADED = 1;
    public static final int SYNC_USED = 2;
    public static final int SYNC_AUTH_BLOCKED = 3;

    public final String id;
    public final String address;
    public final String body;
    public final long time;
    public final String method;     // bkash | nagad | rocket
    public final String trx;        // "" if this SMS is not an incoming payment
    public final double amount;
    public final String from;
    public final int slot;          // 0 unknown, 1 = SIM 1, 2 = SIM 2

    public OwnershipState ownershipState;
    public String ownerProjectId;   // non-empty ONLY when ownershipState == ASSIGNED
    public int syncState;           // SYNC_PENDING, SYNC_UPLOADED, SYNC_USED, SYNC_AUTH_BLOCKED
    public int candidateCount;      // matching project count for AMBIGUOUS diagnostics

    public Sms(String id, String address, String body, long time, String method,
               String trx, double amount, String from, int slot) {
        this(id, address, body, time, method, trx, amount, from, slot,
                OwnershipState.UNASSIGNED, "", SYNC_PENDING, 0);
    }

    public Sms(String id, String address, String body, long time, String method,
               String trx, double amount, String from, int slot,
               OwnershipState ownershipState, String ownerProjectId, int syncState, int candidateCount) {
        this.id = id != null ? id : "";
        this.address = address != null ? address : "";
        this.body = body != null ? body : "";
        this.time = time;
        this.method = method != null ? method : "";
        this.trx = trx != null ? trx : "";
        this.amount = amount;
        this.from = from != null ? from : "";
        this.slot = slot;
        this.ownershipState = ownershipState != null ? ownershipState : OwnershipState.UNASSIGNED;
        if (this.ownershipState == OwnershipState.ASSIGNED
                && ownerProjectId != null && !ownerProjectId.trim().isEmpty()) {
            this.ownerProjectId = ownerProjectId.trim();
        } else {
            if (this.ownershipState == OwnershipState.ASSIGNED) {
                // Fail closed: ASSIGNED without an owner ID is invalid
                this.ownershipState = OwnershipState.LEGACY_UNVERIFIED;
            }
            this.ownerProjectId = "";
        }
        this.syncState = syncState;
        this.candidateCount = Math.max(0, candidateCount);
    }

    public boolean isPayment() { return !trx.isEmpty(); }

    public boolean isAssignedTo(String projectId) {
        return ownershipState == OwnershipState.ASSIGNED
                && projectId != null
                && !projectId.isEmpty()
                && projectId.equals(ownerProjectId);
    }

    public boolean canEnterUploadQueue() {
        return isPayment()
                && ownershipState == OwnershipState.ASSIGNED
                && !ownerProjectId.isEmpty()
                && syncState == SYNC_PENDING;
    }

    public boolean isUsed() {
        return ownershipState == OwnershipState.ASSIGNED && syncState == SYNC_USED;
    }

    public boolean isUploaded() {
        return ownershipState == OwnershipState.ASSIGNED
                && (syncState == SYNC_UPLOADED || syncState == SYNC_USED);
    }

    public void markUploadedForOwner(String projectId) {
        if (!isAssignedTo(projectId)) {
            throw new SecurityException("Cross-project upload state mutation denied");
        }
        this.syncState = SYNC_UPLOADED;
    }

    public void markUsedForOwner(String projectId) {
        if (!isAssignedTo(projectId)) {
            throw new SecurityException("Cross-project acknowledgement denied");
        }
        this.syncState = SYNC_USED;
    }

    public void markAuthBlockedForOwner(String projectId) {
        if (!isAssignedTo(projectId)) {
            throw new SecurityException("Cross-project status mutation denied");
        }
        if (this.syncState == SYNC_PENDING) {
            this.syncState = SYNC_AUTH_BLOCKED;
        }
    }

    public JSONObject toJson() {
        try {
            return new JSONObject()
                    .put("id", id)
                    .put("address", address)
                    .put("body", body)
                    .put("time", time)
                    .put("method", method)
                    .put("trx", trx)
                    .put("amount", amount)
                    .put("from", from)
                    .put("slot", slot)
                    .put("ownershipState", ownershipState.name())
                    .put("ownerProjectId", ownerProjectId)
                    .put("syncState", syncState)
                    .put("candidateCount", candidateCount);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    public static Sms fromJson(JSONObject o) throws JSONException {
        String id = o.getString("id");
        String address = o.optString("address");
        String body = o.optString("body");
        long time = o.optLong("time");
        String method = o.optString("method");
        String trx = o.optString("trx");
        double amount = o.optDouble("amount", 0.0);
        String from = o.optString("from");
        int slot = o.optInt("slot");

        if (o.has("ownershipState")) {
            OwnershipState state;
            try {
                state = OwnershipState.valueOf(o.optString("ownershipState", "LEGACY_UNVERIFIED"));
            } catch (IllegalArgumentException e) {
                state = OwnershipState.LEGACY_UNVERIFIED;
            }
            String owner = o.optString("ownerProjectId", "");
            int syncState = o.optInt("syncState", SYNC_PENDING);
            int cand = o.optInt("candidateCount", 0);
            if (state == OwnershipState.ASSIGNED && owner.trim().isEmpty()) {
                state = OwnershipState.LEGACY_UNVERIFIED;
                owner = "";
                syncState = SYNC_PENDING;
            } else if (state != OwnershipState.ASSIGNED) {
                owner = "";
                if (syncState == SYNC_UPLOADED || syncState == SYNC_USED) {
                    syncState = SYNC_PENDING;
                }
            }
            return new Sms(id, address, body, time, method, trx, amount, from, slot, state, owner, syncState, cand);
        }

        // Legacy migration from multi-target JSON ("targets": { pid -> st })
        JSONObject t = o.optJSONObject("targets");
        if (trx == null || trx.isEmpty() || t == null || t.length() == 0) {
            return new Sms(id, address, body, time, method, trx, amount, from, slot,
                    OwnershipState.UNASSIGNED, "", SYNC_PENDING, 0);
        }
        if (t.length() > 1) {
            // Multiple targets: never guess historical owner; fail closed as LEGACY_UNVERIFIED
            return new Sms(id, address, body, time, method, trx, amount, from, slot,
                    OwnershipState.LEGACY_UNVERIFIED, "", SYNC_PENDING, t.length());
        }

        Iterator<String> it = t.keys();
        String solePid = it.hasNext() ? it.next() : "";
        int legacyState = t.optInt(solePid, 0);
        // Legacy state 3 (cross-blocked) or 0 (unverified pending) or empty pid -> LEGACY_UNVERIFIED
        if (solePid.trim().isEmpty() || legacyState == 3 || legacyState == 0) {
            return new Sms(id, address, body, time, method, trx, amount, from, slot,
                    OwnershipState.LEGACY_UNVERIFIED, "", SYNC_PENDING, 1);
        }
        int mappedSync = (legacyState == 2) ? SYNC_USED : SYNC_UPLOADED;
        return new Sms(id, address, body, time, method, trx, amount, from, slot,
                OwnershipState.ASSIGNED, solePid, mappedSync, 1);
    }
}
