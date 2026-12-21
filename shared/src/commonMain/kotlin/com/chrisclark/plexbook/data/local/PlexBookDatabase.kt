package com.chrisclark.plexbook.data.local

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

@Database(
    entities = [
        BookEntity::class,
        TrackEntity::class,
        ChapterEntity::class,
        PlaybackPositionEntity::class
    ],
    version = 2,
    exportSchema = true
)
@ConstructedBy(PlexBookDatabaseConstructor::class)
abstract class PlexBookDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun trackDao(): TrackDao
    abstract fun chapterDao(): ChapterDao
    abstract fun playbackPositionDao(): PlaybackPositionDao
}

@Suppress("KotlinNoActualForExpect", "EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
expect object PlexBookDatabaseConstructor : RoomDatabaseConstructor<PlexBookDatabase> {
    override fun initialize(): PlexBookDatabase
}

val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE books ADD COLUMN librarySectionKey TEXT")
        connection.execSQL("ALTER TABLE books ADD COLUMN librarySectionTitle TEXT")
    }
}

fun buildPlexBookDatabase(
    builder: RoomDatabase.Builder<PlexBookDatabase>
): PlexBookDatabase {
    return builder
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .addMigrations(MIGRATION_1_2)
        .fallbackToDestructiveMigration(dropAllTables = true)
        .build()
}
