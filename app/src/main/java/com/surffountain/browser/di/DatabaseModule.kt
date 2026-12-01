package com.surffountain.browser.di

import android.content.Context
import androidx.room.Room
import com.surffountain.browser.data.local.SurfFountainDatabase
import com.surffountain.browser.data.local.dao.BookmarkDao
import com.surffountain.browser.data.local.dao.DownloadDao
import com.surffountain.browser.data.local.dao.HistoryDao
import com.surffountain.browser.data.local.dao.TabDao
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
    fun provideDatabase(@ApplicationContext context: Context): SurfFountainDatabase =
        Room.databaseBuilder(
            context,
            SurfFountainDatabase::class.java,
            SurfFountainDatabase.DATABASE_NAME
        )
            // Real migrations first, so an upgrade keeps bookmarks, history and
            // tabs. The destructive fallback now only applies to a database
            // version that has no migration path at all (it used to wipe
            // everything on EVERY schema change).
            .addMigrations(SurfFountainDatabase.MIGRATION_2_3)
            .fallbackToDestructiveMigration()
            .build()

    @Provides
    fun provideBookmarkDao(database: SurfFountainDatabase): BookmarkDao = database.bookmarkDao()

    @Provides
    fun provideHistoryDao(database: SurfFountainDatabase): HistoryDao = database.historyDao()

    @Provides
    fun provideTabDao(database: SurfFountainDatabase): TabDao = database.tabDao()

    @Provides
    fun provideDownloadDao(database: SurfFountainDatabase): DownloadDao = database.downloadDao()
}
