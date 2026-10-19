package com.kronos.nuzlink

import android.app.Application
import com.kronos.nuzlink.di.databaseModule
import com.kronos.nuzlink.di.navigationModule
import com.kronos.nuzlink.di.referenceModule
import com.kronos.nuzlink.di.speciesModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext.startKoin

class NuzlinkApp : Application() {
  override fun onCreate() {
    super.onCreate()
    startKoin {
      androidContext(this@NuzlinkApp)
      modules(databaseModule, speciesModule, referenceModule, navigationModule)
    }
  }
}
