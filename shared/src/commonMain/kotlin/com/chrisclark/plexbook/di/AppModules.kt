package com.chrisclark.plexbook.di

import com.chrisclark.plexbook.data.local.PlexBookDatabase
import com.chrisclark.plexbook.data.prefs.PreferencesRepository
import com.chrisclark.plexbook.data.remote.PlexApiClient
import com.chrisclark.plexbook.data.remote.PodcastApiClient
import com.chrisclark.plexbook.data.remote.createPlatformHttpClient
import com.chrisclark.plexbook.domain.repository.LibraryRepository
import com.chrisclark.plexbook.domain.repository.PlaybackRepository
import com.chrisclark.plexbook.domain.repository.PodcastRepository
import com.chrisclark.plexbook.domain.util.DownloadCoordinator
import com.chrisclark.plexbook.ui.library.LibraryViewModel
import com.chrisclark.plexbook.ui.player.PlayerViewModel
import com.chrisclark.plexbook.ui.settings.PreferencesViewModel
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

expect fun platformModule(): Module

val sharedModule = module {
    single { createPlatformHttpClient() }
    single { get<PlexBookDatabase>().bookDao() }
    single { get<PlexBookDatabase>().trackDao() }
    single { get<PlexBookDatabase>().chapterDao() }
    single { get<PlexBookDatabase>().playbackPositionDao() }
    single { get<PlexBookDatabase>().podcastFeedDao() }
    single { get<PlexBookDatabase>().podcastNowPlayingDao() }

    single { PreferencesRepository(get()) }
    single { DownloadCoordinator() }
    single { PlexApiClient(get(), get()) }
    single { PodcastApiClient(get()) }
    single { PlaybackRepository(get(), get()) }
    single { LibraryRepository(get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    single { PodcastRepository(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }

    viewModel { LibraryViewModel(get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    viewModel { PlayerViewModel(get(), get(), get(), get(), get()) }
    viewModel { PreferencesViewModel(get(), get(), get(), get(), get(), get()) }
}
