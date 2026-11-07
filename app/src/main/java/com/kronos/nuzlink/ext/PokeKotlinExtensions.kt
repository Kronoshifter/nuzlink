package com.kronos.nuzlink.ext

import co.pokeapi.pokekotlin.model.Name

fun List<Name>.findLocalizedName() = find { it.language.name == "en" }?.name
