package code.name.monkey.retromusic.youtube

/** Clasifica el destino configurado para las descargas del POC. */
object YouTubeDownloadDestination {
    const val MEDIA_STORE_VALUE = "mediaStore"

    enum class Kind {
        MEDIA_STORE,
        LEGACY_PATH,
        SAF_TREE
    }

    fun classify(value: String?): Kind = when {
        value.isNullOrBlank() || value == MEDIA_STORE_VALUE -> Kind.MEDIA_STORE
        value.startsWith("content://") -> Kind.SAF_TREE
        else -> Kind.LEGACY_PATH
    }
}
