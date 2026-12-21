package com.chrisclark.plexbook.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import okio.Path.Companion.toPath

fun createAndroidPreferencesDataStore(context: Context): DataStore<Preferences> {
    val file = context.applicationContext.filesDir.resolve(DATASTORE_FILE_NAME)
    return PreferenceDataStoreFactory.createWithPath(
        produceFile = { file.absolutePath.toPath() }
    )
}
