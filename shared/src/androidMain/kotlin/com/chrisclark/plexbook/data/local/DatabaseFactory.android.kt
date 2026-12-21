package com.chrisclark.plexbook.data.local

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase

fun createAndroidDatabaseBuilder(context: Context): RoomDatabase.Builder<PlexBookDatabase> {
    val appContext = context.applicationContext
    val dbFile = appContext.getDatabasePath("plexbook.db")
    return Room.databaseBuilder<PlexBookDatabase>(
        context = appContext,
        name = dbFile.absolutePath
    )
}
