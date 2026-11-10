package com.kronos.nuzlink.di

import co.pokeapi.pokekotlin.PokeApi
import com.kronos.nuzlink.data.db.AppDatabase
import com.kronos.nuzlink.data.species.PokemonCache
import com.kronos.nuzlink.data.species.PokemonRepository
import com.kronos.nuzlink.data.species.PokemonRepositoryImpl
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

/**
 * Pokemon reference graph (design D2): [PokeApi] is the production networked client, shared process-wide so one ktor engine/pool backs
 * every lookup; [PokemonCache] owns the Room-backed cache via [AppDatabase]'s cache DAOs; and [PokemonRepository] is bound to its sole
 * implementation so features inject the domain contract.
 */
val pokemonModule = module {
  includes(apiModule, databaseModule, dispatcherModule)
  single<PokemonCache>()
  single<PokemonRepositoryImpl>() bind PokemonRepository::class
}
