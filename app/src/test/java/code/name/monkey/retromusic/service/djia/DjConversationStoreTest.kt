package code.name.monkey.retromusic.service.djia

import android.app.Application
import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class DjConversationStoreTest {
    private lateinit var context: Context
    private lateinit var store: DjConversationStore

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.filesDir.listFiles()?.filter { it.name == "dj_assistant_conversation.json" }?.forEach(File::delete)
        store = DjConversationStore(context)
    }

    @After
    fun tearDown() {
        context.filesDir.listFiles()?.filter { it.name == "dj_assistant_conversation.json" }?.forEach(File::delete)
    }

    @Test
    fun persistsHistoryAndDeletesEntries() = runBlocking {
        val message = DjAssistantMessage("1", DjAssistantMessageKind.COMMENT, "Grande", 1L, 7L, "Title", "Artist")
        store.add(message)
        assertEquals(listOf(message), store.history())
        store.delete("1")
        assertTrue(store.history().isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsVaultMessages() {
        runBlocking {
            store.add(
                DjAssistantMessage(
                    "vault",
                    DjAssistantMessageKind.COMMENT,
                    "private",
                    1L,
                    code.name.monkey.retromusic.service.vault.VaultSong.VAULT_ID_BASE + 1
                )
            )
        }
    }
}
