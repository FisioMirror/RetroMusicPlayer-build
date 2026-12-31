package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Test

class RecommendationDownloadContractTest {
    @Test
    fun `builds a search query from online candidate metadata`() {
        assertEquals("Bohemian Rhapsody Queen", RecommendationDownloadContract.query(" Bohemian Rhapsody ", " Queen "))
        assertEquals("Bohemian Rhapsody", RecommendationDownloadContract.query("Bohemian Rhapsody", " "))
        assertEquals("", RecommendationDownloadContract.query(" ", ""))
    }
}
