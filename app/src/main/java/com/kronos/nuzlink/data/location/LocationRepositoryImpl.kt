package com.kronos.nuzlink.data.location

import co.pokeapi.pokekotlin.PokeApi
import co.pokeapi.pokekotlin.PokeApi.Default.get
import co.pokeapi.pokekotlin.model.Location
import com.kronos.nuzlink.di.IoDispatcher
import com.kronos.nuzlink.domain.location.LocationRef
import com.kronos.nuzlink.network.NetworkStatus
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class LocationRepositoryImpl(
  private val cache: LocationCache,
  private val pokeApi: PokeApi,
  @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : LocationRepository {
  override fun streamAllLocationsByVersion(versionId: Int): Flow<NetworkStatus<List<LocationRef>>> = flow {
    emit(NetworkStatus.Loading)

    val versionGroup = pokeApi.getVersion(versionId).versionGroup.get()
    val fanOutPermits = Semaphore(8)
    val regions = coroutineScope {
      versionGroup.regions.map { regionHandle -> async { fanOutPermits.withPermit { regionHandle.get() } } }.awaitAll()
    }

    val locations =
      regions
        .flatMap { region ->
          coroutineScope {
            region.locations.map { locationHandle -> async { fanOutPermits.withPermit { locationHandle.get() } } }.awaitAll()
          }
        }
        .filter { location -> location.gameIndices.any { it.generation.id == versionGroup.generation.id } }

    val refs = locations.map { location ->
      cache[LocationCache.Key(location.id)] ?: location.toLocationRef().also { ref -> cache[LocationCache.Key(location.id)] = ref }
    }

    emit(NetworkStatus.Success(refs))
  }
    .flowOn(dispatcher)
    .catch { error -> emit(NetworkStatus.Failure(error)) }

  override fun streamLocation(versionId: Int, locationId: Int): Flow<NetworkStatus<LocationRef>> = flow {
    emit(NetworkStatus.Loading)

    val key = LocationCache.Key(locationId)
    val location = cache[key] ?: pokeApi.getLocation(locationId).toLocationRef().also { location -> cache[key] = location }

    emit(NetworkStatus.Success(location))
  }
    .flowOn(dispatcher)
    .catch { error -> emit(NetworkStatus.Failure(error)) }

  private fun Location.toLocationRef() =
    LocationRef(
      id = id,
      name = names.find { it.language.name == "en" }?.name ?: name,
    )
}
