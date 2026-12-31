/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.fragments.settings

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import androidx.appcompat.app.AlertDialog
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.DialogTransferOptionsBinding
import code.name.monkey.retromusic.databinding.DialogTransferProgressBinding
import code.name.monkey.retromusic.databinding.DialogTransferResultBinding
import code.name.monkey.retromusic.databinding.ItemTransferOptionBinding
import code.name.monkey.retromusic.extensions.applyHeroGradient
import code.name.monkey.retromusic.extensions.fadeSlideIn
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.popIn
import code.name.monkey.retromusic.extensions.themeColorAttr
import com.google.android.material.R as MaterialR
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Diálogos propios para conectores y sincronización de playlists (Spotify, YouTube Music,
 * Deezer y TIDAL). Reemplazan los `setItems` planos por tarjetas con icono, estado y
 * animación de entrada, manteniendo exactamente las mismas acciones y callbacks.
 */
object TransferDialogs {

    data class Option(
        val title: String,
        val subtitle: String? = null,
        val iconRes: Int = R.drawable.ic_library_music
    )

    fun showOptions(
        context: Context,
        title: String,
        message: String? = null,
        iconRes: Int = R.drawable.ic_playlist_play,
        options: List<Option>,
        negativeLabel: Int = R.string.spotify_oauth_cancel,
        onSelect: (Int) -> Unit
    ): AlertDialog {
        val binding = DialogTransferOptionsBinding.inflate(LayoutInflater.from(context))
        binding.transferHero.applyHeroGradient(22)
        binding.transferIcon.setImageResource(iconRes)
        binding.transferIcon.popIn(70L)
        binding.transferTitle.text = title
        binding.transferMessage.text = message.orEmpty()
        binding.transferMessage.visibility = if (message.isNullOrBlank()) View.GONE else View.VISIBLE

        val inflater = LayoutInflater.from(context)
        val dialogRef = arrayOfNulls<AlertDialog>(1)
        options.forEachIndexed { index, option ->
            val row = ItemTransferOptionBinding.inflate(inflater, binding.transferOptions, false)
            row.optionIcon.setImageResource(option.iconRes)
            row.optionTitle.text = option.title
            row.optionSubtitle.text = option.subtitle.orEmpty()
            row.optionSubtitle.visibility = if (option.subtitle.isNullOrBlank()) View.GONE else View.VISIBLE
            row.root.installPressSpring(0.97f)
            row.root.setOnClickListener {
                dialogRef[0]?.dismiss()
                onSelect(index)
            }
            binding.transferOptions.addView(row.root)
            row.root.fadeSlideIn(80L + index * 45L, 12f, 280L)
        }
        val dialog = MaterialAlertDialogBuilder(context)
            .setView(binding.root)
            .setNegativeButton(negativeLabel, null)
            .show()
        dialogRef[0] = dialog
        return dialog
    }

    fun showMessage(
        context: Context,
        title: String,
        message: String,
        iconRes: Int = R.drawable.ic_info_outline,
        positiveLabel: Int = android.R.string.ok,
        negativeLabel: Int? = null,
        onPositive: (() -> Unit)? = null
    ): AlertDialog {
        val binding = DialogTransferResultBinding.inflate(LayoutInflater.from(context))
        binding.transferResultHero.applyHeroGradient(22)
        binding.transferResultIcon.setImageResource(iconRes)
        binding.transferResultIcon.popIn(70L)
        binding.transferResultTitle.text = title
        binding.transferResultMessage.text = message
        val builder = MaterialAlertDialogBuilder(context)
            .setView(binding.root)
            .setPositiveButton(positiveLabel) { _, _ -> onPositive?.invoke() }
        if (negativeLabel != null) builder.setNegativeButton(negativeLabel, null)
        return builder.show()
    }

    fun showProgress(
        context: Context,
        title: String,
        message: String,
        onCancel: () -> Unit
    ): AlertDialog {
        val binding = DialogTransferProgressBinding.inflate(LayoutInflater.from(context))
        binding.transferProgressHero.applyHeroGradient(22)
        binding.transferProgressTitle.text = title
        binding.transferProgressMessage.text = message
        binding.transferProgressBars.setColors(
            context.themeColorAttr(MaterialR.attr.colorOnPrimaryContainer, MaterialR.attr.colorOnSurface),
            context.themeColorAttr(MaterialR.attr.colorPrimary, MaterialR.attr.colorOnSurface)
        )
        binding.transferProgressBars.popIn(70L)
        return MaterialAlertDialogBuilder(context)
            .setView(binding.root)
            .setCancelable(false)
            .setNegativeButton(R.string.spotify_oauth_cancel) { dialog, _ ->
                onCancel()
                dialog.dismiss()
            }
            .show()
    }

    fun showResult(
        context: Context,
        title: String,
        message: String,
        success: Boolean = true
    ): AlertDialog {
        val binding = DialogTransferResultBinding.inflate(LayoutInflater.from(context))
        binding.transferResultHero.applyHeroGradient(22)
        binding.transferResultIcon.setImageResource(
            if (success) R.drawable.ic_check_circle else R.drawable.ic_info_outline
        )
        binding.transferResultIcon.popIn(70L)
        binding.transferResultTitle.text = title
        binding.transferResultMessage.text = message
        return MaterialAlertDialogBuilder(context)
            .setView(binding.root)
            .setPositiveButton(R.string.spotify_sync_close, null)
            .show()
    }

    /** Icono abstracto por servicio (sin logos de marca registrada). */
    fun connectorIcon(kind: code.name.monkey.retromusic.network.transfer.ConnectorKind): Int =
        when (kind) {
            code.name.monkey.retromusic.network.transfer.ConnectorKind.SPOTIFY ->
                R.drawable.ic_library_music
            code.name.monkey.retromusic.network.transfer.ConnectorKind.YOUTUBE_MUSIC ->
                R.drawable.ic_play_circle
            code.name.monkey.retromusic.network.transfer.ConnectorKind.DEEZER ->
                R.drawable.ic_equalizer
            code.name.monkey.retromusic.network.transfer.ConnectorKind.TIDAL ->
                R.drawable.ic_diamond
        }
}
