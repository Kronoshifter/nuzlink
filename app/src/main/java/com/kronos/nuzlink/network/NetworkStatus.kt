package com.kronos.nuzlink.network

sealed interface NetworkStatus<out T> {
  data object Loading : NetworkStatus<Nothing>

  data class Success<T>(val data: T) : NetworkStatus<T>

  data class Failure(val error: Throwable) : NetworkStatus<Nothing>
}
