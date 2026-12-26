/*
 * Copyright (c) 2020 Hemanth Savarla.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 */
package code.name.monkey.retromusic.service.vault

import android.content.Context
import androidx.biometric.BiometricManager
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Derivación y verificación del PIN del baúl (F4/N12).
 *
 * Es código puro (sin Android) para poder testearlo en JVM. Usa PBKDF2WithHmacSHA1 (disponible
 * desde API 10, por lo que cubre el minSdk 24) con 120 000 iteraciones, sal aleatoria de 16 bytes
 * y comparación en tiempo constante. El formato guardado es `v1$<iteraciones>$<sal>$<hash>` en hex.
 */
object VaultPinHasher {

    const val ITERATIONS = 120_000
    const val SALT_BYTES = 16
    const val KEY_BITS = 256
    const val MIN_PIN_LENGTH = 4
    const val MAX_PIN_LENGTH = 12

    private const val PREFIX = "v1"
    private const val HEX = "0123456789abcdef"
    private const val ALGORITHM = "PBKDF2WithHmacSHA1"

    /** El PIN son solo dígitos, entre 4 y 12 (para que sea fácil de tipear con teclado numérico). */
    fun isValidPin(pin: String): Boolean =
        pin.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all { it in '0'..'9' }

    fun createSalt(random: SecureRandom = SecureRandom()): ByteArray =
        ByteArray(SALT_BYTES).also(random::nextBytes)

    fun hash(pin: String, salt: ByteArray, iterations: Int = ITERATIONS): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, KEY_BITS)
        try {
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /** Genera el valor a persistir para un PIN nuevo. */
    fun encode(
        pin: String,
        salt: ByteArray = createSalt(),
        iterations: Int = ITERATIONS
    ): String {
        require(isValidPin(pin)) { "Invalid vault PIN" }
        require(salt.isNotEmpty()) { "Salt must not be empty" }
        val parts = listOf(
            PREFIX,
            iterations.toString(),
            salt.toHex(),
            hash(pin, salt, iterations).toHex()
        )
        return parts.joinToString("\$")
    }

    /** Verifica un PIN contra el valor persistido; nunca lanza por datos corruptos. */
    fun verify(pin: String, stored: String?): Boolean {
        if (stored.isNullOrBlank() || !isValidPin(pin)) return false
        val parts = stored.split('$')
        if (parts.size != 4 || parts[0] != PREFIX) return false
        val iterations = parts[1].toIntOrNull() ?: return false
        if (iterations !in 1..1_000_000) return false
        val salt = parts[2].fromHex() ?: return false
        val expected = parts[3].fromHex() ?: return false
        if (salt.isEmpty() || expected.isEmpty()) return false
        return MessageDigest.isEqual(hash(pin, salt, iterations), expected)
    }

    private fun ByteArray.toHex(): String {
        val out = StringBuilder(size * 2)
        for (byte in this) {
            val value = byte.toInt() and 0xFF
            out.append(HEX[value ushr 4]).append(HEX[value and 0x0F])
        }
        return out.toString()
    }

    private fun String.fromHex(): ByteArray? {
        if (length % 2 != 0) return null
        val out = ByteArray(length / 2)
        for (index in out.indices) {
            val hi = HEX.indexOf(this[index * 2])
            val lo = HEX.indexOf(this[index * 2 + 1])
            if (hi < 0 || lo < 0) return null
            out[index] = ((hi shl 4) or lo).toByte()
        }
        return out
    }
}

/**
 * Bloqueo de acceso al baúl (F4/N12): PIN local + biometría opcional, guardados en un
 * SharedPreferences privado (`vault_lock.xml`) que queda excluido del backup de Android.
 *
 * La biometría nunca reemplaza al PIN: siempre se exige configurar un PIN antes para tener
 * una alternativa accesible y recuperable si el sensor falla.
 */
object VaultLockManager {

    private const val PREFS = "vault_lock"
    private const val KEY_PIN_HASH = "pin_hash"
    private const val KEY_BIOMETRIC = "biometric_enabled"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isLockEnabled(context: Context): Boolean =
        !prefs(context).getString(KEY_PIN_HASH, null).isNullOrBlank()

    /** Guarda un PIN nuevo (reemplaza el anterior). Devuelve false si el PIN no es válido. */
    fun setPin(context: Context, pin: String): Boolean {
        if (!VaultPinHasher.isValidPin(pin)) return false
        return prefs(context).edit()
            .putString(KEY_PIN_HASH, VaultPinHasher.encode(pin))
            .commit()
    }

    fun verifyPin(context: Context, pin: String): Boolean =
        VaultPinHasher.verify(pin, prefs(context).getString(KEY_PIN_HASH, null))

    /** Quita el bloqueo: borra el PIN y desactiva la biometría. */
    fun clearPin(context: Context) {
        prefs(context).edit()
            .remove(KEY_PIN_HASH)
            .putBoolean(KEY_BIOMETRIC, false)
            .commit()
    }

    fun isBiometricEnabled(context: Context): Boolean =
        isLockEnabled(context) && prefs(context).getBoolean(KEY_BIOMETRIC, false)

    fun setBiometricEnabled(context: Context, enabled: Boolean) {
        val effective = enabled && isLockEnabled(context)
        prefs(context).edit().putBoolean(KEY_BIOMETRIC, effective).apply()
    }

    fun isBiometricAvailable(context: Context): Boolean {
        return try {
            BiometricManager.from(context).canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_WEAK
            ) == BiometricManager.BIOMETRIC_SUCCESS
        } catch (e: Exception) {
            false
        }
    }
}
