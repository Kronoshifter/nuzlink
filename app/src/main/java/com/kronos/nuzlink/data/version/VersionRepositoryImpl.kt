package com.kronos.nuzlink.data.version

import co.pokeapi.pokekotlin.PokeApi
import co.pokeapi.pokekotlin.PokeApi.Default.get
import com.kronos.nuzlink.data.AbstractRepository
import com.kronos.nuzlink.data.db.cache.entity.VersionEntity
import com.kronos.nuzlink.di.IoDispatcher
import com.kronos.nuzlink.domain.version.VersionRef
import com.kronos.nuzlink.ext.findLocalizedName
import com.kronos.nuzlink.ext.paginatedPokeFlow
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

class VersionRepositoryImpl(
  cache: VersionCache,
  pokeApi: PokeApi,
  @IoDispatcher dispatcher: CoroutineDispatcher,
) : VersionRepository, AbstractRepository<VersionRef, VersionEntity, VersionCache>(cache, pokeApi, dispatcher) {
  private val syncState: MutableStateFlow<NetworkStatus<Unit>> = MutableStateFlow(NetworkStatus.Loading)

  override fun streamVersions(): Flow<NetworkStatus<List<VersionRef>>> =
    combine(
        cache.streamAll(),
        syncState,
      ) { cachedVersions, syncStatus ->
        when (syncStatus) {
          NetworkStatus.Loading if cachedVersions.isNotEmpty() -> NetworkStatus.Success(cachedVersions)
          NetworkStatus.Loading -> NetworkStatus.Loading
          is NetworkStatus.Failure if cachedVersions.isNotEmpty() -> NetworkStatus.Success(cachedVersions)
          is NetworkStatus.Failure -> NetworkStatus.Failure(syncStatus.error)
          is NetworkStatus.Success -> NetworkStatus.Success(cachedVersions)
        }
      }
      .flowOn(dispatcher)

  override suspend fun syncVersions(forceRefresh: Boolean) {
    syncState.update { NetworkStatus.Loading }

    try {
      val isCacheEmpty = cache.isEmpty()
      val isCacheExpired = cache.isExpired()

      if (!isCacheEmpty && !isCacheExpired && !forceRefresh) {
        syncState.update { NetworkStatus.Success(Unit) }
        return
      }

      if (isCacheExpired || forceRefresh) {
        cache.clear()
      }

      val fanOutPermits = Semaphore(8)

      paginatedVersionFlow().collect { versionHandles ->
        val versionRefs = coroutineScope {
          versionHandles
            .map { handle ->
              async {
                fanOutPermits.withPermit {
                  val version = handle.get()
                  val versionGroup = version.versionGroup.get()

                  VersionRef(
                    id = version.id,
                    name = version.names.findLocalizedName() ?: version.name,
                    versionGroupId = versionGroup.id,
                    generationId = versionGroup.generation.id,
                  )
                }
              }
            }
            .awaitAll()
        }

        cache.saveAll(versionRefs)
      }

      syncState.update { NetworkStatus.Success(Unit) }
    } catch (e: Exception) {
      syncState.update { NetworkStatus.Failure(e) }
    }
  }

  private fun paginatedVersionFlow() = paginatedPokeFlow { offset, pageSize ->
    pokeApi.getVersionList(offset, pageSize)
  }
    .flowOn(dispatcher)
}
