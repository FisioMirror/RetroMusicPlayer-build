package code.name.monkey.retromusic.extensions

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.View
import androidx.core.widget.NestedScrollView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import androidx.recyclerview.widget.RecyclerView
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.service.MusicService
import com.google.android.material.appbar.MaterialToolbar

/**
 * Lovable-UI-DJ (pase 2): piezas de experiencia compartidas por las pantallas DJ.
 *
 * - [DjPlaybackWatcher]: escucha "cambió la canción" / "play-pausa" del servicio sin heredar
 *   AbsMusicServiceActivity (esa base suma historial y conteo de reproducciones; tenerla dos
 *   veces viva duplicaría estadísticas). Sólo refresca la UI.
 * - Transiciones de pantalla tipo Apple Music: la nueva entra con fade + escala, la anterior
 *   se retira un poco hacia atrás. Respeta "reducir animaciones".
 * - Toolbar que aparece al hacer scroll: título oculto sobre el hero y visible al pasarlo,
 *   con superficie sólida teñida (sin sombra ni degradado), y parallax suave del hero.
 */
class DjPlaybackWatcher(
    private val context: Context,
    private val onMetaChanged: () -> Unit,
    private val onPlayStateChanged: () -> Unit
) : DefaultLifecycleObserver {

    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                MusicService.META_CHANGED -> onMetaChanged()
                MusicService.PLAY_STATE_CHANGED -> onPlayStateChanged()
            }
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        if (registered) return
        val filter = IntentFilter().apply {
            addAction(MusicService.META_CHANGED)
            addAction(MusicService.PLAY_STATE_CHANGED)
        }
        runCatching {
            LocalBroadcastManager.getInstance(context).registerReceiver(receiver, filter)
            registered = true
        }
        // Al volver a primer plano, sincroniza por si algo cambió mientras no escuchábamos.
        onMetaChanged()
        onPlayStateChanged()
    }

    override fun onStop(owner: LifecycleOwner) {
        if (!registered) return
        runCatching { LocalBroadcastManager.getInstance(context).unregisterReceiver(receiver) }
        registered = false
    }

    companion object {
        fun attach(
            owner: LifecycleOwner,
            context: Context,
            onMetaChanged: () -> Unit,
            onPlayStateChanged: () -> Unit
        ): DjPlaybackWatcher = DjPlaybackWatcher(
            context.applicationContext,
            onMetaChanged,
            onPlayStateChanged
        ).also { owner.lifecycle.addObserver(it) }
    }
}

/** Llamar justo después de super.onCreate() de una pantalla DJ que se abre. */
@Suppress("DEPRECATION")
fun Activity.djScreenEnter() {
    if (!motionEnabled()) return
    overridePendingTransition(R.anim.dj_screen_enter, R.anim.dj_screen_exit_behind)
}

/** Llamar en finish() de una pantalla DJ. */
@Suppress("DEPRECATION")
fun Activity.djScreenExit() {
    if (!motionEnabled()) return
    overridePendingTransition(R.anim.dj_screen_return, R.anim.dj_screen_exit)
}

/**
 * Toolbar "se asienta" al pasar el hero: el título aparece con fundido, la barra toma una
 * superficie sólida levemente teñida y una línea fina. El hero hace parallax al 30 % y se
 * atenúa, como las cabeceras de álbum de Apple Music / TIDAL.
 */
fun MaterialToolbar.djLinkToScroll(
    scroll: NestedScrollView,
    hero: View,
    title: CharSequence
) {
    val ctx = context
    val base = DjPalette.surface(ctx)
    val settled = DjPalette.tint(ctx, 0.06f)
    this.title = title
    setTitleTextColor(DjPalette.onSurface(ctx).withAlphaF(0f))
    setBackgroundColor(base)
    val motion = ctx.motionEnabled()
    var lastProgress = -1f
    scroll.setOnScrollChangeListener(
        NestedScrollView.OnScrollChangeListener { _, _, y, _, _ ->
            val heroH = hero.height.coerceAtLeast(1)
            val progress = (y / (heroH * 0.6f)).coerceIn(0f, 1f)
            if (motion) {
                hero.translationY = y * 0.3f
                hero.alpha = 1f - (y.toFloat() / heroH).coerceIn(0f, 1f) * 0.35f
            }
            if (kotlin.math.abs(progress - lastProgress) < 0.01f) return@OnScrollChangeListener
            lastProgress = progress
            setTitleTextColor(DjPalette.onSurface(ctx).withAlphaF(progress))
            setBackgroundColor(base.blendToward(settled, progress))
            elevation = 0f
        }
    )
}

/** Igual que [djLinkToScroll] para pantallas cuya parte desplazable es un RecyclerView. */
fun MaterialToolbar.djLinkToScroll(list: RecyclerView, title: CharSequence) {
    val ctx = context
    val base = DjPalette.surface(ctx)
    val settled = DjPalette.tint(ctx, 0.06f)
    this.title = title
    setBackgroundColor(base)
    list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
            val offset = recyclerView.computeVerticalScrollOffset()
            val progress = (offset / ctx.dpToPx(96).toFloat()).coerceIn(0f, 1f)
            setBackgroundColor(base.blendToward(settled, progress))
        }
    })
}
