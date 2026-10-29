package com.kronos.nuzlink.data.location

import com.kronos.nuzlink.domain.location.LocationRef
import com.kronos.nuzlink.network.NetworkStatus
import kotlinx.coroutines.flow.Flow

interface LocationRepository {
  fun streamAllLocationsByVersion(versionId: Int): Flow<NetworkStatus<List<LocationRef>>>

  fun streamLocation(versionId: Int, locationId: Int): Flow<NetworkStatus<LocationRef>>
}
