package com.kronos.nuzlink.ext

import co.pokeapi.pokekotlin.model.Handle
import co.pokeapi.pokekotlin.model.Model
import co.pokeapi.pokekotlin.model.PaginatedList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

private const val PAGE_SIZE = 20

fun <T : Model> paginatedPokeFlow(
  pageSize: Int = PAGE_SIZE,
  request: suspend (offset: Int, pageSize: Int) -> PaginatedList<T>,
): Flow<List<Handle<T>>> = flow {
  var currentOffset = 0
  do {
    val response = request(currentOffset, pageSize)
    emit(response.results)
    currentOffset += pageSize
  } while (response.next != null)
}
