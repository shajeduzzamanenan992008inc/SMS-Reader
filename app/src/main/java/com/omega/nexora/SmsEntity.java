package com.omega.nexora;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Room table for durable offline-first payment records.
 * Sensitive fields (raw address, raw body, sender/receiver/account numbers) are NEVER stored in plaintext SQLite columns;
 * they are authenticated-encrypted into `encrypted_envelope` via Android Keystore AES-256-GCM.
 */
@Entity(
        tableName = "sms_records",
        indices = {
                @Index(value = {"idempotency_key"}, unique = true),
                @Index(value = {"trx"}),
                @Index(value = {"owner_project_id", "lifecycle_state"}),
                @Index(value = {"time_ms"})
        }
)
public class SmsEntity {
    @PrimaryKey
    @NonNull
    @ColumnInfo(name = "id")
    public String id = "";

    @NonNull
    @ColumnInfo(name = "idempotency_key")
    public String idempotencyKey = "";

    @NonNull
    @ColumnInfo(name = "trx")
    public String trx = "";

    @NonNull
    @ColumnInfo(name = "method")
    public String method = "";

    @ColumnInfo(name = "amount")
    public double amount = 0.0;

    @ColumnInfo(name = "time_ms")
    public long timeMs = 0L;

    @ColumnInfo(name = "slot")
    public int slot = 0;

    @NonNull
    @ColumnInfo(name = "ownership_state")
    public String ownershipState = Sms.OwnershipState.UNASSIGNED.name();

    @NonNull
    @ColumnInfo(name = "owner_project_id")
    public String ownerProjectId = "";

    @ColumnInfo(name = "sync_state")
    public int syncState = Sms.SYNC_PENDING;

    @ColumnInfo(name = "candidate_count")
    public int candidateCount = 0;

    @NonNull
    @ColumnInfo(name = "lifecycle_state")
    public String lifecycleState = Sms.SyncLifecycle.PENDING.name();

    @NonNull
    @ColumnInfo(name = "scope_category")
    public String scopeCategory = SmsRedactor.CAT_PAYMENT_CREDIT;

    @ColumnInfo(name = "retry_count")
    public int retryCount = 0;

    @ColumnInfo(name = "last_attempt_at")
    public long lastAttemptAt = 0L;

    @NonNull
    @ColumnInfo(name = "last_sync_error")
    public String lastSyncError = "";

    @NonNull
    @ColumnInfo(name = "server_ack_ref")
    public String serverAckRef = "";

    @NonNull
    @ColumnInfo(name = "encrypted_envelope")
    public String encryptedEnvelope = "";

    @ColumnInfo(name = "created_at")
    public long createdAt = 0L;

    @ColumnInfo(name = "updated_at")
    public long updatedAt = 0L;

    // Room v2 additive non-destructive columns
    @NonNull
    @ColumnInfo(name = "transaction_type", defaultValue = "PAYMENT_RECEIVED")
    public String transactionType = SmsParser.TX_PAYMENT_RECEIVED;

    @NonNull
    @ColumnInfo(name = "direction", defaultValue = "CREDIT")
    public String direction = "CREDIT";

    @NonNull
    @ColumnInfo(name = "currency", defaultValue = "BDT")
    public String currency = "BDT";

    @NonNull
    @ColumnInfo(name = "source_type", defaultValue = "SMS")
    public String sourceType = Sms.SOURCE_SMS;

    @ColumnInfo(name = "transaction_at", defaultValue = "0")
    public long transactionAt = 0L;

    @ColumnInfo(name = "raw_body_cleaned", defaultValue = "0")
    public int rawBodyCleaned = 0;

    @ColumnInfo(name = "raw_cleaned_at", defaultValue = "0")
    public long rawCleanedAt = 0L;

    @ColumnInfo(name = "durable_confirmed", defaultValue = "0")
    public int durableConfirmed = 0;
}
