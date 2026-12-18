package com.omega.nexora;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface SmsDao {
    @Query("SELECT * FROM sms_records ORDER BY time_ms DESC, created_at DESC")
    List<SmsEntity> getAllOrdered();

    @Query("SELECT * FROM sms_records WHERE id = :id LIMIT 1")
    SmsEntity findById(String id);

    @Query("SELECT * FROM sms_records WHERE trx = :trx AND trx != '' LIMIT 1")
    SmsEntity findByTrx(String trx);

    @Query("SELECT * FROM sms_records WHERE idempotency_key = :idempotencyKey LIMIT 1")
    SmsEntity findByIdempotencyKey(String idempotencyKey);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(SmsEntity entity);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertAll(List<SmsEntity> entities);

    @Query("UPDATE sms_records SET sync_state = :syncState, lifecycle_state = :lifecycleState, "
            + "server_ack_ref = :ackRef, last_sync_error = '', updated_at = :updatedAt "
            + "WHERE id = :id AND owner_project_id = :projectId")
    int markSynced(String id, String projectId, int syncState, String lifecycleState, String ackRef, long updatedAt);

    @Query("UPDATE sms_records SET lifecycle_state = :deletedLifecycle, sync_state = :authBlockedState, "
            + "last_sync_error = :reason, updated_at = :updatedAt "
            + "WHERE owner_project_id = :projectId "
            + "AND (sync_state = 0 OR lifecycle_state IN ('RECEIVED','PENDING','SYNCING','RETRY_REQUIRED'))")
    int quarantineDeletedProject(String projectId, String deletedLifecycle, int authBlockedState, String reason, long updatedAt);

    @Query("DELETE FROM sms_records WHERE id = :id AND owner_project_id = :projectId")
    int deleteForOwner(String id, String projectId);

    @Query("DELETE FROM sms_records WHERE id = :id")
    int deleteById(String id);

    @Query("DELETE FROM sms_records")
    void deleteAllSms();

    @Query("SELECT COUNT(*) FROM sms_records")
    int countAll();

    @Query("SELECT COUNT(*) FROM sms_records WHERE lifecycle_state IN ('RECEIVED','PENDING','SYNCING','RETRY_REQUIRED')")
    int countPendingForSync();

    @Query("SELECT COUNT(*) FROM sms_records WHERE lifecycle_state = 'SYNCED' OR sync_state IN (1, 2)")
    int countSynced();

    @Query("SELECT COUNT(*) FROM sms_records WHERE lifecycle_state IN ('FAILED','BLOCKED','DELETED_PROJECT','AMBIGUOUS')")
    int countFailedOrBlocked();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertTombstone(ProjectTombstoneEntity entity);

    @Query("DELETE FROM project_tombstones WHERE project_id = :projectId")
    void deleteTombstone(String projectId);

    @Query("SELECT * FROM project_tombstones WHERE project_id = :projectId LIMIT 1")
    ProjectTombstoneEntity findTombstone(String projectId);

    @Query("SELECT * FROM project_tombstones")
    List<ProjectTombstoneEntity> getAllTombstones();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertCleanupAudit(CleanupAuditEntity audit);

    @Query("SELECT * FROM cleanup_audit_logs ORDER BY cleaned_at DESC LIMIT 100")
    List<CleanupAuditEntity> getCleanupAuditsOrdered();

    @Query("SELECT COUNT(*) FROM cleanup_audit_logs")
    int countCleanupAudits();
}
