package com.omega.nexora;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * Durable Room tombstone recording intentionally deleted Projects so any queued
 * SMS or background retry jobs cannot resurrect or upload to deleted destinations.
 */
@Entity(tableName = "project_tombstones")
public class ProjectTombstoneEntity {
    @PrimaryKey
    @NonNull
    @ColumnInfo(name = "project_id")
    public String projectId = "";

    @ColumnInfo(name = "deleted_at")
    public long deletedAt = 0L;

    @NonNull
    @ColumnInfo(name = "reason")
    public String reason = "USER_DELETED";
}
