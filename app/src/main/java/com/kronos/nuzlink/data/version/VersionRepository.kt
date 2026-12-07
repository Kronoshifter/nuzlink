package com.kronos.nuzlink.data.version

import com.kronos.nuzlink.domain.version.VersionRef
import com.kronos.nuzlink.network.NetworkStatus
import kotlinx.coroutines.flow.Flow

interface VersionRepository {
  fun streamVersions(): Flow<NetworkStatus<List<VersionRef>>>

  suspend fun syncVersions(forceRefresh: Boolean = false)
}
