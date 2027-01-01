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
import code.name.monkey.retromusic.extensions.Ui2Spring
import code.name.monkey.retromusic.extensions.installPressHighlight
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.springAnimate
import android.content.res.ColorStateList
import code.name.monkey.retromusic.extensions.UiTones
import code.name.monkey.retromusic.extensions.applyTileSurface
import code.name.monkey.retromusic.extensions.dpToPx
import code.name.monkey.retromusic.extensions.hapticConfirm
import code.name.monkey.retromusic.extensions.hapticTick
import code.name.monkey.retromusic.extensions.pulseOnce
import code.name.monkey.retromusic.extensions.retintPrimaryToAccent
import code.name.monkey.retromusic.extensions.roundedBg
import code.name.monkey.retromusic.extensions.shakeNo
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.withAlphaF
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Diálogos propios para conectores y sincronización de playlists (Spotify, YouTube Music,
 * Deezer y TIDAL). Reemplazan los `setItems` planos por tarjetas con icono, estado y
 * animación de entrada, manteniendo exactamente las mismas acciones y callbacks.
 */
object TransferDialogs {

    /** Ícono de cabecera en "ficha" plana con el acento de Retro (sin degradados ni morado). */
    private fun ImageView.styleHeroIcon(tone: Int? = null) {
        val p = context.uiPalette()
        val fill = tone ?: p.accent
        background = context.roundedBg(fill, context.dpToPx(18).toFloat())
        imageTintList = ColorStateList.valueOf(
            if (tone == null) p.onAccent else android.graphics.Color.WHITE
        )
    }

    /** Ícono de servicio: ficha tonal suave y glifo con el acento. */
    private fun ImageView.styleServiceIcon() {
        val p = context.uiPalette()
        background = context.roundedBg(p.accent.withAlphaF(0.14f), context.dpToPx(12).toFloat())
        imageTintList = ColorStateList.valueOf(p.accent)
    }

    /** Tiñe los botones del diálogo con el acento una vez mostrado. */
    private fun AlertDialog.tintButtons() {
        val p = context.uiPalette()
        getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(p.accent)
        getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(p.textSecondary)
    }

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
        binding.root.retintPrimaryToAccent()
        binding.transferIcon.setImageResource(iconRes)
        binding.transferIcon.styleHeroIcon()
        binding.transferIcon.popIn(70L)
        binding.transferTitle.text = title
        binding.transferMessage.text = message.orEmpty()
        binding.transferMessage.visibility = if (message.isNullOrBlank()) View.GONE else View.VISIBLE

        val inflater = LayoutInflater.from(context)
        val dialogRef = arrayOfNulls<AlertDialog>(1)
        options.forEachIndexed { index, option ->
            val row = ItemTransferOptionBinding.inflate(inflater, binding.transferOptions, false)
            row.optionIcon.setImageResource(option.iconRes)
            row.optionIcon.styleServiceIcon()
            row.root.applyTileSurface(16)
            row.optionTitle.text = option.title
            row.optionSubtitle.text = option.subtitle.orEmpty()
            row.optionSubtitle.visibility = if (option.subtitle.isNullOrBlank()) View.GONE else View.VISIBLE
            row.root.installPressHighlight(0.975f)
            row.root.contentDescription = listOfNotNull(option.title, option.subtitle).joinToString(". ")
            row.root.setOnClickListener {
                it.hapticTick()
                dialogRef[0]?.dismiss()
                onSelect(index)
            }
            binding.transferOptions.addView(row.root)
            if (context.motionEnabled()) {
                row.root.alpha = 0f
                row.root.translationY = 16f * context.resources.displayMetrics.density
                row.root.springAnimate(Ui2Spring.DEFAULT_SPATIAL, 90L + index * 50L) {
                    alpha(1f); translationY(0f)
                }
            }
        }
        val dialog = MaterialAlertDialogBuilder(context)
            .setView(binding.root)
            .setNegativeButton(negativeLabel, null)
            .show()
        dialog.tintButtons()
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
        binding.root.retintPrimaryToAccent()
        binding.transferResultIcon.setImageResource(iconRes)
        binding.transferResultIcon.styleHeroIcon()
        binding.transferResultIcon.popIn(70L)
        binding.transferResultTitle.text = title
        binding.transferResultMessage.text = message
        val builder = MaterialAlertDialogBuilder(context)
            .setView(binding.root)
            .setPositiveButton(positiveLabel) { _, _ -> onPositive?.invoke() }
        if (negativeLabel != null) builder.setNegativeButton(negativeLabel, null)
        return builder.show().also { it.tintButtons() }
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
        binding.root.retintPrimaryToAccent()
        val p = context.uiPalette()
        binding.transferProgressBars.setColors(p.accent.withAlphaF(0.55f), p.accent)
        binding.transferProgressMessage.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        binding.transferProgressBars.popIn(70L)
        return MaterialAlertDialogBuilder(context)
            .setView(binding.root)
            .setCancelable(false)
            .setNegativeButton(R.string.spotify_oauth_cancel) { dialog, _ ->
                onCancel()
                dialog.dismiss()
            }
            .show()
            .also { it.tintButtons() }
    }

    fun showResult(
        context: Context,
        title: String,
        message: String,
        success: Boolean = true
    ): AlertDialog {
        val binding = DialogTransferResultBinding.inflate(LayoutInflater.from(context))
        binding.transferResultHero.applyHeroGradient(22)
        binding.root.retintPrimaryToAccent()
        binding.transferResultIcon.setImageResource(
            if (success) R.drawable.ic_check_circle else R.drawable.ic_info_outline
        )
        // Éxito en verde sobrio con un latido; fallo en rojo apagado con una sacudida corta.
        binding.transferResultIcon.styleHeroIcon(if (success) UiTones.OK else UiTones.ERROR)
        binding.transferResultIcon.popIn(70L)
        binding.transferResultIcon.postDelayed({
            if (success) {
                binding.transferResultIcon.pulseOnce(1.12f)
                binding.transferResultIcon.hapticConfirm()
            } else {
                binding.transferResultIcon.shakeNo()
            }
        }, 260L)
        binding.transferResultTitle.text = title
        binding.transferResultMessage.text = message
        return MaterialAlertDialogBuilder(context)
            .setView(binding.root)
            .setPositiveButton(R.string.spotify_sync_close, null)
            .show()
            .also { it.tintButtons() }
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
