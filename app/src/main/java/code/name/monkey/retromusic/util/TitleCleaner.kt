/*
 * Copyright (c) 2020 Hemanth Savarla.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 */
package code.name.monkey.retromusic.util

import code.name.monkey.retromusic.service.tagclean.CleanResult
import code.name.monkey.retromusic.service.tagclean.TagCleanPrefs
import code.name.monkey.retromusic.service.tagclean.TitleCleanEngine
import code.name.monkey.retromusic.service.tagclean.TitleCleanRules

/**
 * A1 — Limpieza de sufijos basura en títulos ("Official Video", "320K", "HD", etc.).
 *
 * Fachada estable sobre [TitleCleanEngine] (la usan identificación, metadatos, DJ, salud de
 * biblioteca e importación):
 *  - [clean] quita sólo basura (históricos + los opcionales «no versión» que el usuario active
 *    + sus frases propias) y respeta excepciones. Nunca quita remix/en vivo/nightcore ni toca
 *    «feat.», para no fusionar versiones distintas en DJ/duplicados.
 *  - [cleanForTag] aplica TODAS las reglas del usuario (incluye versiones y «feat.»): es lo que
 *    usa el botón «Limpiar títulos» del editor por lotes, siempre con preview + undo.
 * Si la limpieza dejaría el título vacío, se devuelve el original.
 */
object TitleCleaner {

    @Volatile
    private var cached: TitleCleanRules? = null

    /**
     * Reglas activas. Se leen perezosamente de [TagCleanPrefs]; en tests JVM (sin `App`)
     * caen a [TitleCleanRules.DEFAULT] sin cachear.
     */
    var rules: TitleCleanRules
        get() = cached ?: try {
            TagCleanPrefs.read(code.name.monkey.retromusic.App.getContext()).also { cached = it }
        } catch (t: Throwable) {
            TitleCleanRules.DEFAULT
        }
        set(value) {
            cached = value
        }

    fun clean(title: String): String =
        TitleCleanEngine.clean(title, rules, includeVersionMarkers = false).title

    fun cleanForTag(title: String, customRules: TitleCleanRules = rules): CleanResult =
        TitleCleanEngine.clean(title, customRules, includeVersionMarkers = true)
}
