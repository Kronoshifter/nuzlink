package com.kronos.nuzlink.data.location

import com.kronos.nuzlink.domain.location.LocationRef
import com.kronos.nuzlink.network.NetworkStatus
import kotlinx.coroutines.flow.Flow

interface LocationRepository {
  fun streamAllLocationsByVersion(versionId: Int): Flow<NetworkStatus<List<LocationRef>>>

  suspend fun syncLocationsByVersion(versionId: Int, forceRefresh: Boolean = false)
}
