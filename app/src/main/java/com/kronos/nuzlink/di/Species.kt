package com.kronos.nuzlink.di

import android.content.Context
import co.pokeapi.pokekotlin.PokeApi
import com.kronos.nuzlink.data.species.SpeciesCacheStore
import com.kronos.nuzlink.data.species.SpeciesRepositoryImpl
import com.kronos.nuzlink.domain.species.SpeciesRepository
import kotlinx.serialization.json.Json
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.plugin.module.dsl.create
import org.koin.plugin.module.dsl.single

/**
 * Species reference graph (design D2): [PokeApi] is the production networked client, shared process-wide so one ktor engine/pool backs
 * every lookup; [SpeciesCacheStore] owns the file-backed cache under `filesDir/species_cache`; and [SpeciesRepository] is bound to its sole
 * implementation so features inject the domain contract.
 */
val speciesModule = module {
  includes(serializationModule)
  single<PokeApi> { PokeApi.Default }
  single { create(::createSpeciesCacheStore) }
  single<SpeciesRepositoryImpl>() bind SpeciesRepository::class
}

private const val SPECIES_CACHE = "species_cache"

private fun createSpeciesCacheStore(context: Context, json: Json): SpeciesCacheStore =
  SpeciesCacheStore(
    baseDir = context.filesDir.toPath().resolve(SPECIES_CACHE),
    json = json,
  )
