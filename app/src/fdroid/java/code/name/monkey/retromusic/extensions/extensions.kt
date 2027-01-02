@file:Suppress("UNUSED_PARAMETER", "unused")

package code.name.monkey.retromusic.extensions

import android.content.Context
import android.view.Menu
import androidx.fragment.app.FragmentActivity

fun Context.setUpMediaRouteButton(menu: Menu) {}

fun FragmentActivity.installLanguageAndRecreate(code: String, onInstallComplete: () -> Unit) {
    onInstallComplete()
}

fun Context.installSplitCompat() {}

/** N4: el flavor `fdroid` (foss) no incluye descarga de YouTube. */
fun Context.isYouTubeDownloadAvailable(): Boolean = false

/** No-op: la descarga de YouTube no existe en `fdroid`. */
fun Context.launchYouTubeDownload(source: String? = null): Boolean = false