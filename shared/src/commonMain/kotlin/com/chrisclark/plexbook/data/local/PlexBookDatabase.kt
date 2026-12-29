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
        PlaybackPositionEntity::class,
        PodcastFeedEntity::class,
        PodcastNowPlayingEntity::class
    ],
    version = 8,
    exportSchema = true
)
@ConstructedBy(PlexBookDatabaseConstructor::class)
abstract class PlexBookDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun trackDao(): TrackDao
    abstract fun chapterDao(): ChapterDao
    abstract fun playbackPositionDao(): PlaybackPositionDao
    abstract fun podcastFeedDao(): PodcastFeedDao
    abstract fun podcastNowPlayingDao(): PodcastNowPlayingDao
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

val MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE tracks ADD COLUMN guid TEXT")
        connection.execSQL("ALTER TABLE tracks ADD COLUMN publishedAt INTEGER NOT NULL DEFAULT 0")
        connection.execSQL("ALTER TABLE tracks ADD COLUMN description TEXT")
        connection.execSQL("ALTER TABLE tracks ADD COLUMN isArchived INTEGER NOT NULL DEFAULT 0")
        connection.execSQL("ALTER TABLE tracks ADD COLUMN isFinished INTEGER NOT NULL DEFAULT 0")
        connection.execSQL("ALTER TABLE tracks ADD COLUMN positionMs INTEGER NOT NULL DEFAULT 0")
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `podcast_feeds` (
                `bookId` TEXT NOT NULL,
                `feedUrl` TEXT NOT NULL,
                `username` TEXT,
                `password` TEXT,
                `description` TEXT,
                `lastSyncedAt` INTEGER NOT NULL,
                PRIMARY KEY(`bookId`),
                FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        connection.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_podcast_feeds_feedUrl` ON `podcast_feeds` (`feedUrl`)"
        )
    }
}

val MIGRATION_3_4: Migration = object : Migration(3, 4) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE podcast_feeds ADD COLUMN lastDownloadedAt INTEGER NOT NULL DEFAULT 0")
        connection.execSQL("ALTER TABLE podcast_feeds ADD COLUMN hasUnseenEpisodes INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_4_5: Migration = object : Migration(4, 5) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `podcast_now_playing` (
                `trackId` TEXT NOT NULL,
                `bookId` TEXT NOT NULL,
                `downloadedAt` INTEGER NOT NULL,
                `sortOrder` INTEGER NOT NULL,
                PRIMARY KEY(`trackId`),
                FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_podcast_now_playing_bookId` ON `podcast_now_playing` (`bookId`)"
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_podcast_now_playing_sortOrder` ON `podcast_now_playing` (`sortOrder`)"
        )
        connection.execSQL(
            """
            INSERT OR IGNORE INTO `podcast_now_playing` (`trackId`, `bookId`, `downloadedAt`, `sortOrder`)
            SELECT
                t.id,
                t.bookId,
                CASE
                    WHEN t.publishedAt > 0 THEN t.publishedAt
                    WHEN b.addedAt > 0 THEN b.addedAt
                    ELSE 1
                END AS downloadedAt,
                ROW_NUMBER() OVER (
                    ORDER BY
                        CASE
                            WHEN t.publishedAt > 0 THEN t.publishedAt
                            WHEN b.addedAt > 0 THEN b.addedAt
                            ELSE 1
                        END ASC,
                        t.id ASC
                ) - 1 AS sortOrder
            FROM `tracks` t
            INNER JOIN `books` b ON b.id = t.bookId
            WHERE b.source = 'PODCAST'
              AND t.localUri IS NOT NULL AND t.localUri != ''
              AND t.isArchived = 0
              AND t.isFinished = 0
            """.trimIndent()
        )
    }
}

val MIGRATION_5_6: Migration = object : Migration(5, 6) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE tracks ADD COLUMN thumbUrl TEXT")
    }
}

val MIGRATION_6_7: Migration = object : Migration(6, 7) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE tracks ADD COLUMN chaptersUrl TEXT")
    }
}

val MIGRATION_7_8: Migration = object : Migration(7, 8) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE tracks ADD COLUMN albumRatingKey TEXT")
        connection.execSQL("ALTER TABLE tracks ADD COLUMN albumTitle TEXT")
        connection.execSQL("ALTER TABLE tracks ADD COLUMN artistName TEXT")
    }
}

fun buildPlexBookDatabase(
    builder: RoomDatabase.Builder<PlexBookDatabase>
): PlexBookDatabase {
    return builder
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .addMigrations(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8
        )
        .fallbackToDestructiveMigration(dropAllTables = true)
        .build()
}
