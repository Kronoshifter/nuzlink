package com.kronos.nuzlink.data.location

import co.pokeapi.pokekotlin.PokeApi
import co.pokeapi.pokekotlin.PokeApi.Default.get
import com.kronos.nuzlink.data.AbstractRepository
import com.kronos.nuzlink.data.db.cache.entity.LocationEntity
import com.kronos.nuzlink.di.IoDispatcher
import com.kronos.nuzlink.domain.location.LocationRef
import com.kronos.nuzlink.ext.findLocalizedName
import com.kronos.nuzlink.network.NetworkStatus
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class LocationRepositoryImpl(
  cache: LocationCache,
  pokeApi: PokeApi,
  @IoDispatcher dispatcher: CoroutineDispatcher,
) : LocationRepository, AbstractRepository<LocationRef, LocationEntity, LocationCache>(cache, pokeApi, dispatcher) {
  private val syncState: MutableStateFlow<NetworkStatus<Unit>> = MutableStateFlow(NetworkStatus.Loading)

  override fun streamAllLocationsByVersion(versionId: Int): Flow<NetworkStatus<List<LocationRef>>> =
    combine(
        cache.streamByVersion(versionId),
        syncState,
      ) { cachedLocations, syncStatus ->
        when (syncStatus) {
          NetworkStatus.Loading if cachedLocations.isNotEmpty() -> NetworkStatus.Success(cachedLocations)
          NetworkStatus.Loading -> NetworkStatus.Loading
          is NetworkStatus.Failure if cachedLocations.isNotEmpty() -> NetworkStatus.Success(cachedLocations)
          is NetworkStatus.Failure -> NetworkStatus.Failure(syncStatus.error)
          is NetworkStatus.Success -> NetworkStatus.Success(cachedLocations)
        }
      }
      .flowOn(dispatcher)

  override suspend fun syncLocationsByVersion(versionId: Int, forceRefresh: Boolean) {
    syncState.update { NetworkStatus.Loading }

    try {
      val isCacheEmpty = cache.isEmptyByVersion(versionId)
      val isCacheExpired = cache.isExpiredByVersion(versionId)

      if (!isCacheEmpty && !isCacheExpired && !forceRefresh) {
        syncState.update { NetworkStatus.Success(Unit) }
        return
      }

      if (isCacheExpired || forceRefresh) {
        cache.clearByVersion(versionId)
      }

      val versionGroup = pokeApi.getVersion(versionId).versionGroup.get()
      val fanOutPermits = Semaphore(8)

      val regions = coroutineScope {
        versionGroup.regions.map { regionHandle -> async { fanOutPermits.withPermit { regionHandle.get() } } }.awaitAll()
      }

      val locationRefs =
        regions
          .flatMap { region ->
            coroutineScope {
              region.locations.map { locationHandle -> async { fanOutPermits.withPermit { locationHandle.get() } } }.awaitAll()
            }
          }
          .filter { location -> location.gameIndices.any { it.generation.id == versionGroup.generation.id } }
          .map { location ->
            LocationRef(
              id = location.id,
              versionId = versionId,
              name = location.names.findLocalizedName() ?: location.name,
            )
          }

      cache.saveAll(locationRefs)

      syncState.update { NetworkStatus.Success(Unit) }
    } catch (e: Exception) {
      syncState.update { NetworkStatus.Failure(e) }
    }
  }
}
