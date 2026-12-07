package com.kronos.nuzlink.data

import co.pokeapi.pokekotlin.PokeApi
import kotlinx.coroutines.CoroutineDispatcher

abstract class AbstractRepository<Domain, Entity, Cache : DatabaseCache<Domain, Entity>>(
  protected val cache: Cache,
  protected val pokeApi: PokeApi,
  protected val dispatcher: CoroutineDispatcher,
)
