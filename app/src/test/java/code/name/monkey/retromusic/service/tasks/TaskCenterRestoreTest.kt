package code.name.monkey.retromusic.service.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskCenterRestoreTest {

    @Test
    fun activeSnapshotBecomesInterruptedAndTerminalSnapshotSurvives() {
        val center = TaskCenter()
        center.restoreSnapshots(
            listOf(
                TaskInfo(
                    id = "task-active",
                    kind = TaskKind.DOWNLOAD,
                    title = "",
                    detail = "",
                    state = TaskState.RUNNING,
                    progress = 0.5f,
                    createdAt = 100L
                ),
                TaskInfo(
                    id = "task-done",
                    kind = TaskKind.DJ,
                    title = "",
                    detail = "",
                    state = TaskState.COMPLETED,
                    progress = 1f,
                    createdAt = 90L,
                    finishedAt = 120L
                )
            )
        )

        assertEquals(TaskState.CANCELLED, center.status("task-active"))
        assertEquals(TaskState.COMPLETED, center.status("task-done"))
        val interrupted = center.snapshot().first { it.id == "task-active" }
        assertTrue(interrupted.detail.contains("interrumpida"))
        assertEquals(0.5f, interrupted.progress)
        assertEquals(120L, center.snapshot().first { it.id == "task-done" }.finishedAt)
    }

    @Test
    fun interruptedHealthSnapshotIsReadyAndDoesNotLookRunning() {
        val center = TaskCenter()
        center.restoreSnapshots(
            listOf(
                TaskInfo(
                    id = "task-health",
                    kind = TaskKind.LIBRARY_HEALTH,
                    title = "",
                    detail = "",
                    state = TaskState.RUNNING,
                    progress = 0.4f,
                    createdAt = 100L
                )
            )
        )

        assertTrue(center.historyReady.value)
        assertTrue(center.hasInterrupted(TaskKind.LIBRARY_HEALTH))
        assertEquals(TaskState.CANCELLED, center.status("task-health"))
    }

    @Test
    fun generatedIdsDoNotCollideWithRestoredHistory() {
        val center = TaskCenter()
        center.restoreSnapshots(
            listOf(
                TaskInfo(
                    id = "task-old",
                    kind = TaskKind.ANALYSIS,
                    title = "",
                    detail = "",
                    state = TaskState.COMPLETED,
                    createdAt = 100L
                )
            )
        )

        val first = center.start(TaskKind.ANALYSIS, "new") { }
        val second = center.start(TaskKind.ANALYSIS, "new") { }
        assertNotEquals(first.id, second.id)
        assertNotEquals("task-old", first.id)
        assertNotEquals("task-old", second.id)
    }
}
