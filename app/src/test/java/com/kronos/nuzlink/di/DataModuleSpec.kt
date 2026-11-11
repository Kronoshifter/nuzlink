package com.kronos.nuzlink.di

import co.pokeapi.pokekotlin.PokeApi
import com.kronos.nuzlink.data.db.AppDatabase
import com.kronos.nuzlink.data.db.cache.dao.LocationDao
import com.kronos.nuzlink.data.db.cache.dao.PokemonDao
import com.kronos.nuzlink.data.db.cache.dao.VersionDao
import com.kronos.nuzlink.data.location.LocationCache
import com.kronos.nuzlink.data.location.LocationRepository
import com.kronos.nuzlink.data.location.LocationRepositoryImpl
import com.kronos.nuzlink.data.species.PokemonCache
import com.kronos.nuzlink.data.species.PokemonRepository
import com.kronos.nuzlink.data.species.PokemonRepositoryImpl
import com.kronos.nuzlink.data.version.VersionCache
import com.kronos.nuzlink.data.version.VersionRepository
import com.kronos.nuzlink.data.version.VersionRepositoryImpl
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.mockk
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import org.koin.core.context.GlobalContext.startKoin
import org.koin.core.context.GlobalContext.stopKoin
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.plugin.module.dsl.create
import org.koin.plugin.module.dsl.single

/**
 * Koin spec for the reference data graph (bead m0.15e). A JVM spec has no Android `Context`, so it cannot resolve the production
 * `dataModule` — whose cache bindings build from [AppDatabase]'s cache DAOs. Instead this spec starts its own Koin root that reuses the
 * PRODUCTION repository binding lines (`single<XRepositoryImpl>() bind XRepository::class`) with mockk'd cache-DAO-backed caches and a
 * mockk'd [PokeApi] standing in for the production networked single.
 */
class DataModuleSpec :
  StringSpec({
    val app = startKoin { modules(testDataModule()) }

    "resolving PokemonRepository twice returns the SAME single instance bound to the domain interface" {
      val first = app.koin.get<PokemonRepository>()
      val second = app.koin.get<PokemonRepository>()

      first shouldBe second
      first.shouldBeInstanceOf<PokemonRepositoryImpl>()
    }

    "resolving VersionRepository twice returns the SAME single instance bound to the domain interface" {
      val first = app.koin.get<VersionRepository>()
      val second = app.koin.get<VersionRepository>()

      first shouldBe second
      first.shouldBeInstanceOf<VersionRepositoryImpl>()
    }

    "resolving LocationRepository twice returns the SAME single instance bound to the domain interface" {
      val first = app.koin.get<LocationRepository>()
      val second = app.koin.get<LocationRepository>()

      first shouldBe second
      first.shouldBeInstanceOf<LocationRepositoryImpl>()
    }
  }) {
  init {
    afterSpec { stopKoin() }
  }
}

private fun testDataModule() = module {
  single<PokeApi> { mockk() }
  single<CoroutineDispatcher>(named<IoDispatcher>()) { create(::ioDispatcherForSpec) }
  single { create(::pokemonCacheForSpec) }
  single { create(::versionCacheForSpec) }
  single { create(::locationCacheForSpec) }
  single<PokemonRepositoryImpl>() bind PokemonRepository::class
  single<VersionRepositoryImpl>() bind VersionRepository::class
  single<LocationRepositoryImpl>() bind LocationRepository::class
}

private fun ioDispatcherForSpec() = Dispatchers.IO

private fun pokemonCacheForSpec(): PokemonCache = PokemonCache(mockk<PokemonDao>(), Dispatchers.IO)

private fun versionCacheForSpec(): VersionCache = VersionCache(mockk<VersionDao>(), Dispatchers.IO)

private fun locationCacheForSpec(): LocationCache = LocationCache(mockk<LocationDao>(), Dispatchers.IO)
