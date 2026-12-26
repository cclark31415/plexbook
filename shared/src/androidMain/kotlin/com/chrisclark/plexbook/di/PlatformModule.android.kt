package com.chrisclark.plexbook.di

import com.chrisclark.plexbook.auth.AndroidExternalBrowserLauncher
import com.chrisclark.plexbook.connectivity.AndroidNetworkMonitor
import com.chrisclark.plexbook.data.local.PlexBookDatabase
import com.chrisclark.plexbook.data.local.buildPlexBookDatabase
import com.chrisclark.plexbook.data.local.createAndroidDatabaseBuilder
import com.chrisclark.plexbook.data.prefs.createAndroidPreferencesDataStore
import com.chrisclark.plexbook.download.AndroidDownloadController
import com.chrisclark.plexbook.files.AndroidLocalFileByteReader
import com.chrisclark.plexbook.files.AndroidLocalFileImporter
import com.chrisclark.plexbook.playback.AndroidAudioPlayerController
import com.chrisclark.plexbook.platform.AudioPlayerController
import com.chrisclark.plexbook.platform.DownloadController
import com.chrisclark.plexbook.platform.ExternalBrowserLauncher
import com.chrisclark.plexbook.platform.LocalFileByteReader
import com.chrisclark.plexbook.platform.LocalFileImporter
import com.chrisclark.plexbook.platform.NetworkMonitor
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

actual fun platformModule(): Module = module {
    single<PlexBookDatabase> { buildPlexBookDatabase(createAndroidDatabaseBuilder(androidContext())) }
    single { createAndroidPreferencesDataStore(androidContext()) }
    single<NetworkMonitor> { AndroidNetworkMonitor(androidContext()) }
    single<ExternalBrowserLauncher> { AndroidExternalBrowserLauncher(androidContext()) }
    single<LocalFileByteReader> { AndroidLocalFileByteReader(androidContext()) }
    single<LocalFileImporter> { AndroidLocalFileImporter(androidContext(), get(), get(), get(), get()) }
    single<DownloadController> { AndroidDownloadController(androidContext(), get(), get(), get(), get()) }
    single<AudioPlayerController> { AndroidAudioPlayerController(androidContext()) }
}
