package com.omega.nexora;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

/**
 * Offline-first durable Room database for SMS queue/history and Project deletion tombstones.
 * Sensitive payload strings are AES-256-GCM encrypted before insertion via Store's CryptoEngine.
 */
@Database(
        entities = {SmsEntity.class, ProjectTombstoneEntity.class},
        version = 1,
        exportSchema = true
)
public abstract class NexoraDatabase extends RoomDatabase {

    private static final String DB_NAME = "nexora_offline.db";
    private static volatile NexoraDatabase instance;

    public abstract SmsDao smsDao();

    public static synchronized NexoraDatabase getInstance(Context ctx) {
        if (instance == null) {
            Context app = ctx.getApplicationContext();
            instance = Room.databaseBuilder(app, NexoraDatabase.class, DB_NAME)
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
