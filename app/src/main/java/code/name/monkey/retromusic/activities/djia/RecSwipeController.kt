package code.name.monkey.retromusic.activities.djia

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.HapticFeedbackConstants
import androidx.appcompat.content.res.AppCompatResources
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.extensions.DjPalette
import kotlin.math.abs
import kotlin.math.min

/**
 * Lovable-UI-DJ (pase 3): gestos de deslizar en las tarjetas de recomendación, al estilo
 * de Apple Music / Spotify.
 *
 * - Deslizar a la derecha → "Sonará a continuación" (fondo acento sólido, icono de cola).
 * - Deslizar a la izquierda → "Ocultar" (fondo neutro teñido, icono de cerrar).
 *
 * El fondo se revela detrás de la tarjeta con las esquinas de la tarjeta; el icono crece
 * y vibra una vez al cruzar el umbral para que se sienta "enganchado". Sin degradados.
 */
class RecSwipeController(
    context: Context,
    private val canSwipe: (RecyclerView.ViewHolder) -> Boolean,
    private val onPlayNext: (Int) -> Unit,
    private val onHide: (Int) -> Unit
) : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {

    private val density = context.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val radius = context.resources.getDimension(R.dimen.dj_ui_card_radius)
    private val nextIcon: Drawable? =
        AppCompatResources.getDrawable(context, R.drawable.ic_playlist_play)?.mutate()
    private val hideIcon: Drawable? =
        AppCompatResources.getDrawable(context, R.drawable.ic_close)?.mutate()
    private val armed = HashSet<RecyclerView.ViewHolder>()

    override fun getMovementFlags(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int =
        if (canSwipe(viewHolder)) super.getMovementFlags(recyclerView, viewHolder) else 0

    override fun onMove(
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        target: RecyclerView.ViewHolder
    ): Boolean = false

    override fun getSwipeThreshold(viewHolder: RecyclerView.ViewHolder): Float = 0.33f

    override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
        armed.remove(viewHolder)
        val pos = viewHolder.bindingAdapterPosition
        if (pos == RecyclerView.NO_POSITION) return
        if (direction == ItemTouchHelper.RIGHT) onPlayNext(pos) else onHide(pos)
    }

    override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
        super.clearView(recyclerView, viewHolder)
        viewHolder.itemView.rotation = 0f
        armed.remove(viewHolder)
    }

    override fun onChildDraw(
        c: Canvas,
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        dX: Float,
        dY: Float,
        actionState: Int,
        isCurrentlyActive: Boolean
    ) {
        if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE && dX != 0f) {
            val item = viewHolder.itemView
            val context = item.context
            rect.set(item.left.toFloat(), item.top.toFloat(), item.right.toFloat(), item.bottom.toFloat())
            val right2left = dX < 0f
            val accent = DjPalette.accent(context)
            val bg = if (right2left) DjPalette.tint(context, 0.22f) else accent
            val fg = if (right2left) DjPalette.onSurface(context) else DjPalette.onAccent(context)
            val threshold = item.width * getSwipeThreshold(viewHolder)
            val progress = min(1f, abs(dX) / threshold)

            paint.color = bg
            paint.alpha = (110 + 145 * progress).toInt().coerceAtMost(255)
            c.drawRoundRect(rect, radius, radius, paint)

            val icon = if (right2left) hideIcon else nextIcon
            if (icon != null) {
                val size = ((20f + 6f * progress) * density).toInt()
                val margin = (24f * density).toInt()
                val cy = ((rect.top + rect.bottom) / 2f).toInt()
                val l = if (right2left) rect.right.toInt() - margin - size else rect.left.toInt() + margin
                icon.setBounds(l, cy - size / 2, l + size, cy + size / 2)
                icon.setTint(fg)
                icon.alpha = (90 + 165 * progress).toInt().coerceAtMost(255)
                icon.draw(c)
            }

            val nowArmed = abs(dX) >= threshold
            if (nowArmed && isCurrentlyActive && armed.add(viewHolder)) {
                item.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            } else if (!nowArmed) {
                armed.remove(viewHolder)
            }
            // Leve inclinación de la tarjeta mientras se arrastra (como una carta).
            item.rotation = if (isCurrentlyActive) (dX / item.width) * 2.5f else 0f
        } else {
            viewHolder.itemView.rotation = 0f
        }
        super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
    }
}

/**
 * Canciones ocultadas por el usuario en Recomendaciones. Se recuerdan 30 días y luego
 * vuelven a ser candidatas (el gusto cambia). Sólo ids locales; nada sale del dispositivo.
 */
class RecHiddenStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("dj_rec_hidden", Context.MODE_PRIVATE)

    fun ids(now: Long = System.currentTimeMillis()): Set<Long> {
        val expired = mutableListOf<String>()
        val out = HashSet<Long>()
        for ((k, v) in prefs.all) {
            val ts = (v as? Long) ?: continue
            if (now - ts > TTL_MS) expired += k else k.toLongOrNull()?.let(out::add)
        }
        if (expired.isNotEmpty()) prefs.edit().apply { expired.forEach(::remove) }.apply()
        return out
    }

    fun hide(songId: Long) = prefs.edit().putLong(songId.toString(), System.currentTimeMillis()).apply()
    fun unhide(songId: Long) = prefs.edit().remove(songId.toString()).apply()
    fun clear() = prefs.edit().clear().apply()
    fun count(): Int = ids().size

    private companion object {
        const val TTL_MS = 30L * 24 * 60 * 60 * 1000
    }
}
