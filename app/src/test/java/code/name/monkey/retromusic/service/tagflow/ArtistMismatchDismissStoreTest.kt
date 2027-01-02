package code.name.monkey.retromusic.service.tagflow

import android.content.Context
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ArtistMismatchDismissStoreTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        clearPreferences()
    }

    @After
    fun tearDown() {
        clearPreferences()
    }

    @Test
    fun dismissPersistsAndCanBeReverted() {
        val store = ArtistMismatchDismissStore(context)
        assertFalse(store.isDismissed(7L))

        store.dismiss(7L)
        assertTrue(store.isDismissed(7L))
        assertTrue(ArtistMismatchDismissStore(context).isDismissed(7L))

        store.undismiss(7L)
        assertFalse(store.isDismissed(7L))
        assertFalse(ArtistMismatchDismissStore(context).isDismissed(7L))
    }

    private fun clearPreferences() {
        context.getSharedPreferences("artist_mismatch_dismissed", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }
}
