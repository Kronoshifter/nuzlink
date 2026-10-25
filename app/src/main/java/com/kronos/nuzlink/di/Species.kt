package com.kronos.nuzlink.di

import android.content.Context
import co.pokeapi.pokekotlin.PokeApi
import com.kronos.nuzlink.data.species.SpeciesCache
import com.kronos.nuzlink.data.species.SpeciesRepositoryImpl
import com.kronos.nuzlink.domain.species.SpeciesRepository
import kotlinx.serialization.json.Json
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.plugin.module.dsl.create
import org.koin.plugin.module.dsl.single

/**
 * Species reference graph (design D2): [PokeApi] is the production networked client, shared process-wide so one ktor engine/pool backs
 * every lookup; [SpeciesCache] owns the file-backed cache under `noBackupFilesDir/species_cache`; and [SpeciesRepository] is bound to its
 * sole implementation so features inject the domain contract.
 */
val speciesModule = module {
  includes(serializationModule)
  single<PokeApi> { PokeApi.Default }
  single { create(::createSpeciesCache) }
  single<SpeciesRepositoryImpl>() bind SpeciesRepository::class
}

private const val SPECIES_CACHE = "species_cache"

private fun createSpeciesCache(context: Context, json: Json): SpeciesCache =
  SpeciesCache(
    baseDir = context.noBackupFilesDir.toPath().resolve(SPECIES_CACHE),
    json = json,
  )
