@file:Suppress("InjectDispatcher")

package com.kronos.nuzlink.di

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import org.koin.core.annotation.Qualifier
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.koin.plugin.module.dsl.create

@Qualifier annotation class MainDispatcher

@Qualifier annotation class IoDispatcher

@Qualifier annotation class DefaultDispatcher

@Qualifier annotation class UnconfinedDispatcher

val dispatcherModule = module {
  single<CoroutineDispatcher>(named<MainDispatcher>()) { create(::mainDispatcher) }
  single<CoroutineDispatcher>(named<IoDispatcher>()) { create(::ioDispatcher) }
  single<CoroutineDispatcher>(named<DefaultDispatcher>()) { create(::defaultDispatcher) }
  single<CoroutineDispatcher>(named<UnconfinedDispatcher>()) { create(::unconfinedDispatcher) }
}

private fun mainDispatcher() = Dispatchers.Main

private fun ioDispatcher() = Dispatchers.IO

private fun defaultDispatcher() = Dispatchers.Default

private fun unconfinedDispatcher() = Dispatchers.Unconfined
