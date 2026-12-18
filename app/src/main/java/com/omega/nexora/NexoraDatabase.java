package com.omega.nexora;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

/**
 * Offline-first durable Room database for payment records, project tombstones,
 * and verified local cleanup audit logs. Uses explicit non-destructive migrations.
 */
@Database(
        entities = {SmsEntity.class, ProjectTombstoneEntity.class, CleanupAuditEntity.class},
        version = 2,
        exportSchema = true
)
public abstract class NexoraDatabase extends RoomDatabase {

    private static final String DB_NAME = "nexora_offline.db";
    private static volatile NexoraDatabase instance;

    public static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE sms_records ADD COLUMN transaction_type TEXT NOT NULL DEFAULT 'PAYMENT_RECEIVED'");
            db.execSQL("ALTER TABLE sms_records ADD COLUMN direction TEXT NOT NULL DEFAULT 'CREDIT'");
            db.execSQL("ALTER TABLE sms_records ADD COLUMN currency TEXT NOT NULL DEFAULT 'BDT'");
            db.execSQL("ALTER TABLE sms_records ADD COLUMN source_type TEXT NOT NULL DEFAULT 'SMS'");
            db.execSQL("ALTER TABLE sms_records ADD COLUMN transaction_at INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE sms_records ADD COLUMN raw_body_cleaned INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE sms_records ADD COLUMN raw_cleaned_at INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE sms_records ADD COLUMN durable_confirmed INTEGER NOT NULL DEFAULT 0");
            db.execSQL("CREATE TABLE IF NOT EXISTS `cleanup_audit_logs` ("
                    + "`id` TEXT NOT NULL, "
                    + "`sms_id` TEXT NOT NULL, "
                    + "`project_id` TEXT NOT NULL, "
                    + "`trx` TEXT NOT NULL, "
                    + "`server_ack_ref` TEXT NOT NULL, "
                    + "`trigger_mode` TEXT NOT NULL, "
                    + "`cleaned_at` INTEGER NOT NULL, "
                    + "PRIMARY KEY(`id`))");
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_cleanup_audit_logs_project_id_cleaned_at` "
                    + "ON `cleanup_audit_logs` (`project_id`, `cleaned_at`)");
        }
    };

    public abstract SmsDao smsDao();

    public static synchronized NexoraDatabase getInstance(Context ctx) {
        if (instance == null) {
            Context app = ctx.getApplicationContext();
            instance = Room.databaseBuilder(app, NexoraDatabase.class, DB_NAME)
                    .addMigrations(MIGRATION_1_2)
                    .allowMainThreadQueries()
                    .build();
        }
        return instance;
    }

    static synchronized void closeAndResetForTesting(Context ctx, boolean deleteDbFile) {
        if (instance != null) {
            try {
                instance.close();
            } catch (Exception ignored) { }
            instance = null;
        }
        if (deleteDbFile && ctx != null) {
            try {
                ctx.getApplicationContext().deleteDatabase(DB_NAME);
            } catch (Exception ignored) { }
        }
    }
}
