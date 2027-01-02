package code.name.monkey.retromusic.service.djia

import android.content.Context
import android.content.Intent

object RecommendationDownloadContract {
    fun query(title: String, artist: String): String =
        listOf(title.trim(), artist.trim()).filter { it.isNotEmpty() }.joinToString(" ")

    fun searchIntent(context: Context, title: String, artist: String): Intent =
        Intent(Intent.ACTION_SEND)
            .setPackage(context.packageName)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, query(title, artist))
}
