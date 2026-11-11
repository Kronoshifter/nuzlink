package com.kronos.nuzlink.di

import co.pokeapi.pokekotlin.PokeApi
import com.kronos.nuzlink.data.db.AppDatabase
import com.kronos.nuzlink.data.location.LocationCache
import com.kronos.nuzlink.data.location.LocationRepository
import com.kronos.nuzlink.data.location.LocationRepositoryImpl
import com.kronos.nuzlink.data.species.PokemonCache
import com.kronos.nuzlink.data.species.PokemonRepository
import com.kronos.nuzlink.data.species.PokemonRepositoryImpl
import com.kronos.nuzlink.data.version.VersionCache
import com.kronos.nuzlink.data.version.VersionRepository
import com.kronos.nuzlink.data.version.VersionRepositoryImpl
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

/**
 * The reference data graph (design D2) for all three reference families (pokemon, version, location): each cache owns its Room-backed
 * partition via [AppDatabase]'s cache DAOs; [PokeApi] is the production networked client, shared process-wide so one ktor engine/pool backs
 * every lookup; and each repository is bound to its domain contract so features inject the interface.
 */
val dataModule = module {
  includes(apiModule, databaseModule, dispatcherModule)
  single<PokemonCache>()
  single<VersionCache>()
  single<LocationCache>()
  single<PokemonRepositoryImpl>() bind PokemonRepository::class
  single<VersionRepositoryImpl>() bind VersionRepository::class
  single<LocationRepositoryImpl>() bind LocationRepository::class
}
