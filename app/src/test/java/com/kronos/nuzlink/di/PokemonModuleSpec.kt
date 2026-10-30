package com.kronos.nuzlink.di

import co.pokeapi.pokekotlin.PokeApi
import com.kronos.nuzlink.data.species.PokemonCache
import com.kronos.nuzlink.data.species.PokemonRepository
import com.kronos.nuzlink.data.species.PokemonRepositoryImpl
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.mockk
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import org.koin.core.context.GlobalContext.startKoin
import org.koin.core.context.GlobalContext.stopKoin
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.plugin.module.dsl.create
import org.koin.plugin.module.dsl.single

/**
 * Koin spec for the pokemon graph (bead m0.13 verify clause). A JVM spec has no Android `Context`, so it cannot resolve the production
 * `pokemonModule` — whose store binding builds from `Context.noBackupFilesDir`. Instead this spec starts its own Koin root that reuses the
 * PRODUCTION repository binding (`single<PokemonRepositoryImpl>() bind PokemonRepository::class`) with a JVM temp-dir [PokemonCache] and a
 * mockk'd [PokeApi] standing in for the production networked single.
 */
class PokemonModuleSpec :
  StringSpec({
    val app = startKoin { modules(testPokemonModule()) }

    "resolving PokemonRepository twice returns the SAME single instance bound to the domain interface" {
      val first = app.koin.get<PokemonRepository>()
      val second = app.koin.get<PokemonRepository>()

      first shouldBe second
      first.shouldBeInstanceOf<PokemonRepositoryImpl>()
    }
  }) {
  init {
    afterSpec { stopKoin() }
  }
}

private fun testPokemonModule() = module {
  single<PokeApi> { mockk() }
  single<CoroutineDispatcher>(named<IoDispatcher>()) { create(::ioDispatcherForSpec) }
  single { create(::pokemonCacheForSpec) }
  single<PokemonRepositoryImpl>() bind PokemonRepository::class
}

private fun ioDispatcherForSpec() = Dispatchers.IO

private const val POKEMON_MODULE_SPEC = "pokemon-module-spec"

private fun pokemonCacheForSpec(): PokemonCache = PokemonCache(createTempDirectory(POKEMON_MODULE_SPEC), Json { ignoreUnknownKeys = true })
