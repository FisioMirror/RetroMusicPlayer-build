/*
 * Copyright (c) 2020 Hemanth Savarla.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 */
package code.name.monkey.retromusic.service

import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.TransferListener
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import java.io.File
import java.io.IOException

/**
 * Routes encrypted vault blobs through a private seekable plaintext cache; all other media uses
 * Media3's regular data source. Each created data source owns and deletes its playback cache.
 */
@UnstableApi
class VaultDataSource(private val context: Context) : DataSource.Factory {

    override fun createDataSource(): DataSource = RoutedDataSource(context.applicationContext)

    private class RoutedDataSource(private val context: Context) : DataSource {
        private val defaultFactory = DefaultDataSource.Factory(context)
        private val transferListeners = mutableListOf<TransferListener>()
        private var delegate: DataSource? = null
        private var decryptedCopy: File? = null

        override fun addTransferListener(transferListener: TransferListener) {
            transferListeners += transferListener
            delegate?.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            close()
            return try {
                val sourceFile = dataSpec.uri.path?.let { File(it) }
                val vaultFile = sourceFile?.takeIf { VaultCryptoStore.isVaultFile(context, it) }
                val rewrittenSpec = if (vaultFile != null) {
                    val copy = VaultCryptoStore.createPlaybackCopy(context, vaultFile)
                    decryptedCopy = copy
                    dataSpec.buildUpon().setUri(Uri.fromFile(copy)).build()
                } else {
                    dataSpec
                }
                delegate = (if (vaultFile == null) {
                    defaultFactory.createDataSource()
                } else {
                    FileDataSource()
                }).also { dataSource ->
                    transferListeners.forEach(dataSource::addTransferListener)
                }
                delegate!!.open(rewrittenSpec)
            } catch (e: Exception) {
                closeAfterFailure()
                if (e is IOException) throw e
                throw IOException("Could not open the private vault track", e)
            }
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            delegate?.read(buffer, offset, length)
                ?: throw IOException("Data source is not open")

        override fun getUri(): Uri? = delegate?.uri

        override fun close() {
            var failure: IOException? = null
            try {
                delegate?.close()
            } catch (e: IOException) {
                failure = e
            } finally {
                delegate = null
                decryptedCopy?.let { copy ->
                    if (copy.exists() && !copy.delete()) {
                        val cleanupFailure = IOException("Could not remove the private playback cache")
                        if (failure == null) failure = cleanupFailure else failure?.addSuppressed(cleanupFailure)
                    } else {
                        decryptedCopy = null
                    }
                }
            }
            failure?.let { throw it }
        }

        private fun closeAfterFailure() {
            try {
                close()
            } catch (_: IOException) {
                // Preserve the original open failure.
            }
        }
    }

    companion object {
        fun createFor(context: Context): VaultDataSource = VaultDataSource(context)
    }
}
