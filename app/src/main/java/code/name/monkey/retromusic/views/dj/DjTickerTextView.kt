package code.name.monkey.retromusic.views.dj

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.animation.PathInterpolator
import code.name.monkey.retromusic.extensions.motionEnabled
import com.google.android.material.textview.MaterialTextView

/**
 * Línea de estado / nota del DJ (Lovable-UI-DJ). Igual que un TextView para la lógica
 * (`text = ...`), pero:
 *  - cambia de texto con un fundido corto en lugar de saltar;
 *  - se oculta sola cuando el texto queda vacío y reaparece con fundido al recibir uno.
 * Así la nota del DJ y el progreso de las herramientas se leen como un "ticker" vivo
 * debajo del hero, al estilo del subtítulo de Spotify DJ.
 */
class DjTickerTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.textViewStyle
) : MaterialTextView(context, attrs, defStyleAttr) {

    // Falso mientras corre el constructor de TextView (que ya llama a setText).
    private var ready = false
    private var pending: CharSequence? = null
    private var animating = false

    init {
        ready = true
        visibility = if (text.isNullOrBlank()) View.GONE else View.VISIBLE
    }

    override fun setText(text: CharSequence?, type: BufferType?) {
        if (!ready) {
            super.setText(text, type)
            return
        }
        if (text?.toString() == this.text?.toString() && !animating) {
            applyVisibility(text)
            return
        }
        if (!context.motionEnabled() || !isAttachedToWindow || visibility != View.VISIBLE) {
            super.setText(text, type)
            applyVisibility(text, fade = context.motionEnabled() && isAttachedToWindow)
            return
        }
        pending = text
        if (animating) return
        animating = true
        animate().cancel()
        animate().alpha(0f).translationY(-dp(3f)).setDuration(110L).setInterpolator(EASE)
            .withEndAction {
                val next = pending
                pending = null
                super.setText(next, BufferType.NORMAL)
                translationY = dp(3f)
                animating = false
                if (next.isNullOrBlank()) {
                    alpha = 1f
                    translationY = 0f
                    visibility = View.GONE
                } else {
                    animate().alpha(1f).translationY(0f).setDuration(220L)
                        .setInterpolator(EASE).start()
                }
            }.start()
    }

    private fun applyVisibility(text: CharSequence?, fade: Boolean = false) {
        if (text.isNullOrBlank()) {
            visibility = View.GONE
            return
        }
        if (visibility != View.VISIBLE) {
            visibility = View.VISIBLE
            if (fade) {
                alpha = 0f
                translationY = dp(6f)
                animate().alpha(1f).translationY(0f).setDuration(260L).setInterpolator(EASE).start()
            }
        }
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density

    private companion object {
        val EASE = PathInterpolator(0.2f, 0f, 0f, 1f)
    }
}
