package com.kronos.nuzlink.di

import org.koin.dsl.module

/**
 * The navigation graph. Empty in M0: the Nav3 shell is self-contained and binds nothing. Route-key providers and navigation composition
 * land when navigation is modularized, a later milestone.
 */
val navigationModule = module {}
