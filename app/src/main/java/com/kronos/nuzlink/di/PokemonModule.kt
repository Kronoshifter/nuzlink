package com.kronos.nuzlink.di

import android.content.Context
import co.pokeapi.pokekotlin.PokeApi
import com.kronos.nuzlink.data.species.PokemonCache
import com.kronos.nuzlink.data.species.PokemonRepository
import com.kronos.nuzlink.data.species.PokemonRepositoryImpl
import kotlinx.serialization.json.Json
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.plugin.module.dsl.create
import org.koin.plugin.module.dsl.single

/**
 * Pokemon reference graph (design D2): [PokeApi] is the production networked client, shared process-wide so one ktor engine/pool backs
 * every lookup; [PokemonCache] owns the file-backed cache under `noBackupFilesDir/pokemon_cache`; and [PokemonRepository] is bound to its
 * sole implementation so features inject the domain contract.
 */
val pokemonModule = module {
  includes(apiModule, serializationModule)
  single { create(::createPokemonCache) }
  single<PokemonRepositoryImpl>() bind PokemonRepository::class
}

private const val POKEMON_CACHE = "pokemon_cache"

private fun createPokemonCache(context: Context, json: Json): PokemonCache =
  PokemonCache(
    baseDir = context.noBackupFilesDir.toPath().resolve(POKEMON_CACHE),
    json = json,
  )
