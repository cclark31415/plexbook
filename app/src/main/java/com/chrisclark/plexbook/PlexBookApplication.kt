package com.chrisclark.plexbook

import android.app.Application
import com.chrisclark.plexbook.di.platformModule
import com.chrisclark.plexbook.di.sharedModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class PlexBookApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@PlexBookApplication)
            modules(platformModule(), sharedModule)
        }
    }
}
