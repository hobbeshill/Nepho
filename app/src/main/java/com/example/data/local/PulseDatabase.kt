package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PulseNotificationEntity::class,
        ExtractedLinkEntity::class,
        DigestSettingsEntity::class,
        DigestEventEntity::class,
        DigestSummaryEntity::class,
        CaptureDiagnosticEntity::class,
        TaskItemEntity::class
    ],
    version = 12,
    exportSchema = false
)
abstract class PulseDatabase : RoomDatabase() {
    abstract fun pulseDao(): PulseDao

    companion object {
        @Volatile
        private var INSTANCE: PulseDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pulse_notifications ADD COLUMN isStarred INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE pulse_notifications ADD COLUMN reminderAt INTEGER")
                db.execSQL("ALTER TABLE pulse_notifications ADD COLUMN reminderNote TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_pulse_notifications_isStarred ON pulse_notifications(isStarred)")
                db.execSQL("ALTER TABLE extracted_links ADD COLUMN isStarred INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_extracted_links_isStarred ON extracted_links(isStarred)")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // The digest feature was removed entirely
                db.execSQL("DROP TABLE IF EXISTS digest_summaries")
                // Rebuild pulse_notifications without the removed isSimulated column
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `pulse_notifications_new` (" +
                        "`key` TEXT NOT NULL, " +
                        "`notificationId` INTEGER NOT NULL, " +
                        "`packageName` TEXT NOT NULL, " +
                        "`appLabel` TEXT NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`body` TEXT NOT NULL, " +
                        "`postTime` INTEGER NOT NULL, " +
                        "`isRead` INTEGER NOT NULL, " +
                        "`isDismissed` INTEGER NOT NULL, " +
                        "`canReply` INTEGER NOT NULL, " +
                        "`secondaryActionsJson` TEXT NOT NULL, " +
                        "`repliesJson` TEXT NOT NULL, " +
                        "`urlsJson` TEXT NOT NULL, " +
                        "`sourceChannel` TEXT NOT NULL, " +
                        "`isStarred` INTEGER NOT NULL, " +
                        "`reminderAt` INTEGER, " +
                        "`reminderNote` TEXT, " +
                        "PRIMARY KEY(`key`))"
                )
                db.execSQL(
                    "INSERT INTO pulse_notifications_new (" +
                        "`key`, notificationId, packageName, appLabel, title, body, postTime, " +
                        "isRead, isDismissed, canReply, secondaryActionsJson, repliesJson, " +
                        "urlsJson, sourceChannel, isStarred, reminderAt, reminderNote) " +
                        "SELECT `key`, notificationId, packageName, appLabel, title, body, postTime, " +
                        "isRead, isDismissed, canReply, secondaryActionsJson, repliesJson, " +
                        "urlsJson, sourceChannel, isStarred, reminderAt, reminderNote " +
                        "FROM pulse_notifications"
                )
                db.execSQL("DROP TABLE pulse_notifications")
                db.execSQL("ALTER TABLE pulse_notifications_new RENAME TO pulse_notifications")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pulse_notifications_postTime` ON `pulse_notifications` (`postTime`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pulse_notifications_packageName` ON `pulse_notifications` (`packageName`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pulse_notifications_isStarred` ON `pulse_notifications` (`isStarred`)")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pulse_notifications ADD COLUMN imageUri TEXT")
            }
        }

        internal val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `digest_settings` (`id` INTEGER NOT NULL, `enabled` INTEGER NOT NULL, `nextEnd` INTEGER NOT NULL, `lastError` TEXT, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `digest_events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `capturedAt` INTEGER NOT NULL, `appLabel` TEXT NOT NULL, `title` TEXT NOT NULL, `body` TEXT NOT NULL, `urlsJson` TEXT NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_digest_events_capturedAt` ON `digest_events` (`capturedAt`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `digest_summaries` (`endTime` INTEGER NOT NULL, `startTime` INTEGER NOT NULL, `summary` TEXT NOT NULL, `urlsJson` TEXT NOT NULL, PRIMARY KEY(`endTime`))")
            }
        }

        internal val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `capture_diagnostics` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`timestamp` INTEGER NOT NULL, " +
                        "`packageName` TEXT NOT NULL, " +
                        "`appLabel` TEXT NOT NULL, " +
                        "`titlePreview` TEXT NOT NULL, " +
                        "`outcome` TEXT NOT NULL, " +
                        "`detail` TEXT NOT NULL)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_capture_diagnostics_timestamp` " +
                        "ON `capture_diagnostics` (`timestamp`)"
                )
            }
        }

        internal val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `tasks` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`text` TEXT NOT NULL, " +
                        "`isCompleted` INTEGER NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`completedAt` INTEGER)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_tasks_isCompleted` ON `tasks` (`isCompleted`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_tasks_createdAt` ON `tasks` (`createdAt`)"
                )
            }
        }

        internal val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE pulse_notifications ADD COLUMN conversationTurnsJson TEXT NOT NULL DEFAULT '[]'"
                )
            }
        }

        internal val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tasks_sortOrder` ON `tasks` (`sortOrder`)")
                db.execSQL(
                    "UPDATE tasks SET sortOrder = (" +
                        "SELECT COUNT(*) FROM tasks AS t2 " +
                        "WHERE t2.isCompleted = tasks.isCompleted AND (" +
                        "t2.createdAt > tasks.createdAt OR (t2.createdAt = tasks.createdAt AND t2.id > tasks.id)" +
                        ")" +
                    ")"
                )
            }
        }

        internal val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pulse_notifications ADD COLUMN account TEXT")
            }
        }

        internal val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN isImportant INTEGER NOT NULL DEFAULT 0")
            }
        }

        internal val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("UPDATE pulse_notifications SET isStarred = 0")
                db.execSQL("UPDATE extracted_links SET isStarred = 0")
            }
        }

        fun getInstance(context: Context): PulseDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PulseDatabase::class.java,
                    "nepho_database"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12
                    )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
