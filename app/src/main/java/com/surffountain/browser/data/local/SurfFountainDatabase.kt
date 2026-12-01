package com.surffountain.browser.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.surffountain.browser.data.local.dao.BookmarkDao
import com.surffountain.browser.data.local.dao.DownloadDao
import com.surffountain.browser.data.local.dao.HistoryDao
import com.surffountain.browser.data.local.dao.TabDao
import com.surffountain.browser.data.local.entity.BookmarkEntity
import com.surffountain.browser.data.local.entity.DownloadEntity
import com.surffountain.browser.data.local.entity.HistoryEntity
import com.surffountain.browser.data.local.entity.TabEntity

@Database(
    entities = [BookmarkEntity::class, HistoryEntity::class, TabEntity::class, DownloadEntity::class],
    version = 3,
    exportSchema = true
)
abstract class SurfFountainDatabase : RoomDatabase() {
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun historyDao(): HistoryDao
    abstract fun tabDao(): TabDao
    abstract fun downloadDao(): DownloadDao

    companion object {
        const val DATABASE_NAME = "surf_fountain.db"

        /**
         * 2 -> 3: downloads gain the page they came from and the reason a
         * download failed. Both are nullable, so existing rows stay valid and
         * bookmarks, history and tabs are untouched (a destructive fallback
         * would have wiped them).
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN referrer TEXT")
                db.execSQL("ALTER TABLE downloads ADD COLUMN failureReason INTEGER")
            }
        }
    }
}
