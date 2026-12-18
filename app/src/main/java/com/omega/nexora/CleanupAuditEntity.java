package com.omega.nexora;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Audit log entry for verified post-sync local raw SMS payload cleanup.
 * Never logs raw SMS body or personal sensitive content.
 */
@Entity(
        tableName = "cleanup_audit_logs",
        indices = {
                @Index(value = {"project_id", "cleaned_at"})
        }
)
public class CleanupAuditEntity {
    @PrimaryKey
    @NonNull
    @ColumnInfo(name = "id")
    public String id = "";

    @NonNull
    @ColumnInfo(name = "sms_id")
    public String smsId = "";

    @NonNull
    @ColumnInfo(name = "project_id")
    public String projectId = "";

    @NonNull
    @ColumnInfo(name = "trx")
    public String trx = "";

    @NonNull
    @ColumnInfo(name = "server_ack_ref")
    public String serverAckRef = "";

    @NonNull
    @ColumnInfo(name = "trigger_mode")
    public String triggerMode = "AUTO_POST_SYNC";

    @ColumnInfo(name = "cleaned_at")
    public long cleanedAt = 0L;
}
