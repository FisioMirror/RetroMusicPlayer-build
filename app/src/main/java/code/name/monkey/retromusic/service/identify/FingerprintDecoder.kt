/*
 * Copyright (c) 2020 Hemanth Savarla.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 */
package code.name.monkey.retromusic.service.identify

/** Utilidades para huellas Chromaprint crudas, sin comprimir ni codificar en base64. */
object FingerprintDecoder {

    const val DEFAULT_HAMMING_THRESHOLD = 0.30f

    /** Convierte los enteros de fpcalc `-raw` a sus bits de 32 bits, conservando el patrón. */
    fun parseRawFingerprint(raw: String): IntArray? {
        if (raw.isBlank()) return null
        val values = raw.split(',').map { it.trim() }
        if (values.isEmpty() || values.any { it.isEmpty() }) return null
        val result = IntArray(values.size)
        for (index in values.indices) {
            val value = values[index].toLongOrNull() ?: return null
            if (value !in Int.MIN_VALUE.toLong()..0xFFFFFFFFL) return null
            result[index] = value.toInt()
        }
        return result.takeIf { it.isNotEmpty() }
    }

    /** Distancia de Hamming normalizada entre dos huellas crudas de igual longitud. */
    fun hammingDistance(a: IntArray, b: IntArray): Float? {
        if (a.size != b.size || a.isEmpty()) return null
        var differences = 0
        for (index in a.indices) {
            differences += java.lang.Integer.bitCount(a[index] xor b[index])
        }
        return differences / (a.size * 32f)
    }

    fun similarity(a: IntArray, b: IntArray): Float? =
        hammingDistance(a, b)?.let { 1.0f - it }
}
