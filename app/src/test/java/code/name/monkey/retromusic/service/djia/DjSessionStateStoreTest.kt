package code.name.monkey.retromusic.service.djia

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class DjSessionStateStoreTest {
    private lateinit var context: Context
    private lateinit var store: DjSessionStateStore

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("dj_session_labels", Context.MODE_PRIVATE).edit().clear().commit()
        store = DjSessionStateStore(context)
    }

    @Test
    fun persistsOnlySessionLabels() {
        store.write(
            DjAssistantContext(
                surface = DjSurface.VAULT,
                currentTrack = DjTrackContext(7L, "Private title", "Private artist", true),
                vaultUnlocked = true,
                mood = "focus",
                status = "estudiando",
                activity = "lectura"
            )
        )

        val restored = store.read()
        assertEquals("focus", restored.mood)
        assertEquals("estudiando", restored.status)
        assertEquals("lectura", restored.activity)
        assertEquals(DjSurface.HOME, restored.surface)
        assertNull(restored.currentTrack)
        assertEquals(false, restored.vaultUnlocked)
    }
}
