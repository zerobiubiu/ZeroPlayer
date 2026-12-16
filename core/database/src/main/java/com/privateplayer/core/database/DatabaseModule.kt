package com.privateplayer.core.database

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.privateplayer.core.database.dao.FolderDao
import com.privateplayer.core.database.dao.ImportTaskDao
import com.privateplayer.core.database.dao.MediaDao
import com.privateplayer.core.database.dao.PlaybackHistoryDao
import com.privateplayer.core.database.dao.PlaylistDao
import com.privateplayer.core.database.dao.TrashEntryDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): PrivatePlayerDatabase =
        openDatabase(context, PrivatePlayerDatabase.NAME)

    fun openDatabase(context: Context, name: String): PrivatePlayerDatabase =
        Room.databaseBuilder(context, PrivatePlayerDatabase::class.java, name)
            // WAL：导入任务在后台写、UI 同时读，避免互相阻塞。
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .build()

    /** v2：媒体表记录每个视频上次选中的字幕轨，用于下次打开时恢复。 */
    private val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE media ADD COLUMN selectedSubtitleTrackId TEXT")
        }
    }

    private val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE media ADD COLUMN subtitleDelayMs INTEGER NOT NULL DEFAULT 0")
        }
    }

    /** v4：私有回收站条目表。 */
    private val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `trash_entries` (" +
                    "`id` TEXT NOT NULL, `name` TEXT NOT NULL, `originalPath` TEXT NOT NULL, " +
                    "`isDirectory` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `deletedAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`id`))",
            )
        }
    }

    @Provides
    fun provideMediaDao(database: PrivatePlayerDatabase): MediaDao = database.mediaDao()

    @Provides
    fun provideFolderDao(database: PrivatePlayerDatabase): FolderDao = database.folderDao()

    @Provides
    fun providePlaylistDao(database: PrivatePlayerDatabase): PlaylistDao = database.playlistDao()

    @Provides
    fun providePlaybackHistoryDao(database: PrivatePlayerDatabase): PlaybackHistoryDao =
        database.playbackHistoryDao()

    @Provides
    fun provideImportTaskDao(database: PrivatePlayerDatabase): ImportTaskDao = database.importTaskDao()

    @Provides
    fun provideTrashEntryDao(database: PrivatePlayerDatabase): TrashEntryDao = database.trashEntryDao()
}
