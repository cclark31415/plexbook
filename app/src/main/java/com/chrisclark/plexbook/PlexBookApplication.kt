package com.chrisclark.plexbook

import android.app.Application
import androidx.work.Configuration
import com.chrisclark.plexbook.di.platformModule
import com.chrisclark.plexbook.di.sharedModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import java.util.concurrent.Executors

class PlexBookApplication : Application(), Configuration.Provider {

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setExecutor(Executors.newFixedThreadPool(8))
            .setTaskExecutor(Executors.newFixedThreadPool(8))
            .build()

    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@PlexBookApplication)
            modules(platformModule(), sharedModule)
        }
    }
}
