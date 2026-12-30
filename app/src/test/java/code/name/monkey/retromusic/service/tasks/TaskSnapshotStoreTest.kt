package code.name.monkey.retromusic.service.tasks

import android.app.Application
import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class TaskSnapshotStoreTest {
    private lateinit var context: Context
    private lateinit var store: TaskSnapshotStore

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        deleteHistory()
        store = TaskSnapshotStore(context)
    }

    @After
    fun tearDown() {
        deleteHistory()
    }

    @Test
    fun roundTripKeepsProgressButExcludesSensitiveText() = runBlocking {
        store.write(
            listOf(
                TaskInfo(
                    id = "task-private",
                    kind = TaskKind.DOWNLOAD,
                    title = "Canción privada",
                    detail = "https://example.invalid/private",
                    state = TaskState.RUNNING,
                    progress = 0.42f,
                    createdAt = 100L,
                    error = "/storage/emulated/0/private.mp3"
                )
            )
        )

        val restored = store.read().single()
        assertEquals("task-private", restored.id)
        assertEquals(TaskKind.DOWNLOAD, restored.kind)
        assertEquals(TaskState.RUNNING, restored.state)
        assertEquals(0.42f, restored.progress)
        assertEquals("", restored.title)
        assertEquals("", restored.detail)
        assertNull(restored.error)

        val raw = File(context.filesDir, "task_history.json").readText()
        assertFalse(raw.contains("Canción privada"))
        assertFalse(raw.contains("example.invalid"))
        assertFalse(raw.contains("private.mp3"))
    }

    @Test
    fun terminalSnapshotRoundTrips() = runBlocking {
        store.write(
            listOf(
                TaskInfo(
                    id = "task-done",
                    kind = TaskKind.DJ,
                    title = "DJ",
                    detail = "ready",
                    state = TaskState.COMPLETED,
                    progress = 1f,
                    createdAt = 100L,
                    finishedAt = 200L
                )
            )
        )

        val restored = store.read().single()
        assertEquals(TaskState.COMPLETED, restored.state)
        assertEquals(200L, restored.finishedAt)
        assertEquals(1f, restored.progress)
    }

    private fun deleteHistory() {
        File(context.filesDir, "task_history.json").delete()
    }
}
