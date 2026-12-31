package code.name.monkey.retromusic.youtube

import org.junit.Assert.assertEquals
import org.junit.Test

class YouTubeDownloadDestinationTest {

    @Test
    fun blankOrMediaStoreUseLibrary() {
        assertEquals(
            YouTubeDownloadDestination.Kind.MEDIA_STORE,
            YouTubeDownloadDestination.classify(null)
        )
        assertEquals(
            YouTubeDownloadDestination.Kind.MEDIA_STORE,
            YouTubeDownloadDestination.classify("")
        )
        assertEquals(
            YouTubeDownloadDestination.Kind.MEDIA_STORE,
            YouTubeDownloadDestination.classify(YouTubeDownloadDestination.MEDIA_STORE_VALUE)
        )
    }

    @Test
    fun contentUriUsesSafTree() {
        assertEquals(
            YouTubeDownloadDestination.Kind.SAF_TREE,
            YouTubeDownloadDestination.classify("content://com.android.externalstorage.documents/tree/primary%3ADownload")
        )
    }

    @Test
    fun filePathUsesLegacyPath() {
        assertEquals(
            YouTubeDownloadDestination.Kind.LEGACY_PATH,
            YouTubeDownloadDestination.classify("/storage/emulated/0/Music")
        )
    }
}
