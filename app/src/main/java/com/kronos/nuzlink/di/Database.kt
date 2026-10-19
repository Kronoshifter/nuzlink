package com.kronos.nuzlink.di

import org.koin.dsl.module

/**
 * Database graph (design D2). Seed skeleton: AppDatabase eager `single(createdAtStart)`, DAO bindings, JournalWriter impl (D8), and
 * repository factories land with the Room v1 schema and journal beads.
 */
val databaseModule = module {}
