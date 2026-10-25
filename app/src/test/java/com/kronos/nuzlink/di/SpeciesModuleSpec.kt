package com.kronos.nuzlink.di

import co.pokeapi.pokekotlin.PokeApi
import com.kronos.nuzlink.data.species.SpeciesCacheStore
import com.kronos.nuzlink.data.species.SpeciesRepositoryImpl
import com.kronos.nuzlink.domain.species.SpeciesRepository
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.mockk
import kotlin.io.path.createTempDirectory
import kotlinx.serialization.json.Json
import org.koin.core.context.GlobalContext.startKoin
import org.koin.core.context.GlobalContext.stopKoin
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.plugin.module.dsl.create
import org.koin.plugin.module.dsl.single

/**
 * Koin spec for the species graph (bead m0.13 verify clause). A JVM spec has no Android `Context`, so it cannot resolve the production
 * `speciesModule` — whose store binding builds from `Context.filesDir`. Instead this spec starts its own Koin root that reuses the
 * PRODUCTION repository binding (`single<SpeciesRepositoryImpl>() bind SpeciesRepository::class`) with a JVM temp-dir [SpeciesCacheStore]
 * and a mockk'd [PokeApi] standing in for the production networked single.
 */
class SpeciesModuleSpec :
  StringSpec({
    val app = startKoin { modules(testSpeciesModule()) }

    "resolving SpeciesRepository twice returns the SAME single instance bound to the domain interface" {
      val first = app.koin.get<SpeciesRepository>()
      val second = app.koin.get<SpeciesRepository>()

      first shouldBe second
      first.shouldBeInstanceOf<SpeciesRepositoryImpl>()
    }
  }) {
  init {
    afterSpec { stopKoin() }
  }
}

private fun testSpeciesModule() = module {
  single<PokeApi> { mockk() }
  single { create(::speciesCacheStoreForSpec) }
  single<SpeciesRepositoryImpl>() bind SpeciesRepository::class
}

private const val SPECIES_MODULE_SPEC = "species-module-spec"

private fun speciesCacheStoreForSpec(): SpeciesCacheStore =
  SpeciesCacheStore(createTempDirectory(SPECIES_MODULE_SPEC), Json { ignoreUnknownKeys = true })
