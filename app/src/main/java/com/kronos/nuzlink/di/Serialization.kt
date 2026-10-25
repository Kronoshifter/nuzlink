package com.kronos.nuzlink.di

import kotlinx.serialization.json.Json
import org.koin.dsl.module
import org.koin.plugin.module.dsl.create

val serializationModule = module { single { create(::json) } }

fun json() = Json { ignoreUnknownKeys = true }
