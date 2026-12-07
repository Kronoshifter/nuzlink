package com.kronos.nuzlink.di

import co.pokeapi.pokekotlin.PokeApi
import org.koin.dsl.module

val apiModule = module { single<PokeApi> { PokeApi.Default } }
