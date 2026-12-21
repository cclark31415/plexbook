package com.chrisclark.plexbook.di

import com.chrisclark.plexbook.data.local.PlexBookDatabase
import com.chrisclark.plexbook.data.local.buildPlexBookDatabase
import com.chrisclark.plexbook.data.local.createIosDatabaseBuilder
import com.chrisclark.plexbook.data.prefs.createIosPreferencesDataStore
import com.chrisclark.plexbook.platform.AudioPlayerController
import com.chrisclark.plexbook.platform.DownloadController
import com.chrisclark.plexbook.platform.ExternalBrowserLauncher
import com.chrisclark.plexbook.platform.IosAudioPlayerController
import com.chrisclark.plexbook.platform.IosDownloadController
import com.chrisclark.plexbook.platform.IosExternalBrowserLauncher
import com.chrisclark.plexbook.platform.IosLocalFileByteReader
import com.chrisclark.plexbook.platform.IosLocalFileImporter
import com.chrisclark.plexbook.platform.IosNetworkMonitor
import com.chrisclark.plexbook.platform.LocalFileByteReader
import com.chrisclark.plexbook.platform.LocalFileImporter
import com.chrisclark.plexbook.platform.NetworkMonitor
import org.koin.core.module.Module
import org.koin.dsl.module

actual fun platformModule(): Module = module {
    single<PlexBookDatabase> { buildPlexBookDatabase(createIosDatabaseBuilder()) }
    single { createIosPreferencesDataStore() }
    single<NetworkMonitor> { IosNetworkMonitor() }
    single<ExternalBrowserLauncher> { IosExternalBrowserLauncher() }
    single<LocalFileByteReader> { IosLocalFileByteReader() }
    single<LocalFileImporter> { IosLocalFileImporter() }
    single<DownloadController> { IosDownloadController() }
    single<AudioPlayerController> { IosAudioPlayerController() }
}
