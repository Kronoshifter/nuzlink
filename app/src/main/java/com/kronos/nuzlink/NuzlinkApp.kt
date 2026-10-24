package com.kronos.nuzlink

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.crossfade
import com.kronos.nuzlink.di.databaseModule
import com.kronos.nuzlink.di.dispatcherModule
import com.kronos.nuzlink.di.navigationModule
import com.kronos.nuzlink.di.referenceModule
import com.kronos.nuzlink.di.speciesModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext.startKoin

class NuzlinkApp : Application(), SingletonImageLoader.Factory {
  override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context).crossfade(true).build()

  override fun onCreate() {
    super.onCreate()
    startKoin {
      androidContext(this@NuzlinkApp)
      modules(dispatcherModule, databaseModule, speciesModule, referenceModule, navigationModule)
    }
  }
}
