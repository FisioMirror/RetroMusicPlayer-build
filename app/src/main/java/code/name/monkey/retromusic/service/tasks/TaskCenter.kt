/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program.
 * If not, see <https://www.gnu.org/licenses/>.
 */
package code.name.monkey.retromusic.service.tasks

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.yield
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

enum class TaskKind { ANALYSIS, DOWNLOAD, MODEL, DJ, RECOMMENDATION, LIBRARY_HEALTH }

enum class TaskState {
    PENDING,
    RUNNING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED;

    val isTerminal: Boolean
        get() = this == COMPLETED || this == FAILED || this == CANCELLED
}

typealias TaskStatus = TaskState

data class TaskInfo(
    val id: String,
    val kind: TaskKind,
    val title: String,
    val detail: String,
    val state: TaskState,
    val progress: Float? = null,
    val canPause: Boolean = false,
    val canCancel: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val finishedAt: Long? = null,
    val error: String? = null
) {
    val isActive: Boolean
        get() = state == TaskState.PENDING || state == TaskState.RUNNING || state == TaskState.PAUSED
}

data class TaskEntry(
    val id: String,
    val status: TaskStatus,
    val createdAt: Long,
    val startedAt: Long? = null,
    val finishedAt: Long? = null,
    val error: String? = null
)

class TaskCancelledException(message: String? = null) : CancellationException(message)

class TaskHandle internal constructor(
    private val center: TaskCenter,
    val id: String
) {
    val isActive: Boolean
        get() = center.status(id)?.let { !it.isTerminal } == true

    val isCancelled: Boolean
        get() = center.status(id) == TaskState.CANCELLED

    suspend fun awaitActive() = center.awaitActive(id)

    fun updateProgress(value: Float? = null, detail: String? = null) =
        center.updateProgress(id, value, detail)

    fun updateDetail(text: String) = center.updateDetail(id, text)

    fun complete(detail: String? = null) = center.completeHandle(id, detail)

    fun fail(message: String? = null) = center.failHandle(id, message)

    fun cancel(): Boolean = center.cancel(id)
}

class TaskCenter(
    maxConcurrent: Int = 2,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default)
) {
    private data class MutableTask(
        val id: String,
        val kind: TaskKind,
        val title: String,
        var detail: String,
        var state: TaskState,
        val stateFlow: MutableStateFlow<TaskState>,
        var progress: Float? = null,
        val canPause: Boolean,
        val canCancel: Boolean,
        val createdAt: Long = System.currentTimeMillis(),
        var startedAt: Long? = null,
        var finishedAt: Long? = null,
        var error: String? = null,
        var blockFinished: Boolean = false,
        val block: (suspend (TaskHandle) -> Unit)? = null,
        val onCancel: (() -> Unit)? = null
    )

    private val tasksMap = ConcurrentHashMap<String, MutableTask>()
    private val jobs = ConcurrentHashMap<String, Job>()
    private val semaphore = Semaphore(maxConcurrent.coerceAtLeast(1))
    private val lock = Any()
    private val _tasks = MutableStateFlow<List<TaskInfo>>(emptyList())
    val taskFlow: Flow<List<TaskInfo>> = _tasks.asStateFlow()
    private val _historyReady = MutableStateFlow(false)
    val historyReady = _historyReady.asStateFlow()
    private val listeners = CopyOnWriteArrayList<(List<TaskInfo>) -> Unit>()

    val size: Int
        get() = tasksMap.size

    fun all(): List<TaskEntry> = tasksMap.values.map { it.toEntry() }.sortedByDescending { it.createdAt }

    fun active(): List<TaskEntry> = tasksMap.values
        .filter { it.state == TaskState.RUNNING }
        .map { it.toEntry() }
        .sortedByDescending { it.createdAt }

    fun pending(): List<TaskEntry> = tasksMap.values
        .filter { it.state == TaskState.PENDING }
        .map { it.toEntry() }
        .sortedBy { it.createdAt }

    fun status(id: String): TaskStatus? = tasksMap[id]?.state

    fun hasInterrupted(kind: TaskKind): Boolean {
        val latest = tasksMap.values.filter { it.kind == kind }.maxByOrNull { it.createdAt }
            ?: return false
        return latest.state == TaskState.CANCELLED && !latest.error.isNullOrBlank()
    }

    fun snapshot(): List<TaskInfo> = _tasks.value

    fun addListener(listener: (List<TaskInfo>) -> Unit) {
        listeners.add(listener)
    }

    fun restoreSnapshots(history: List<TaskInfo>) {
        var changed = false
        history.forEach { saved ->
            if (saved.id.length > 100 || saved.id.any { !it.isLetterOrDigit() && it != '-' && it != '_' }) return@forEach
            if (tasksMap.containsKey(saved.id)) return@forEach
            val interrupted = saved.isActive
            val state = if (interrupted) TaskState.CANCELLED else saved.state
            val now = System.currentTimeMillis()
            val task = MutableTask(
                id = saved.id,
                kind = saved.kind,
                title = "",
                detail = if (interrupted) "Tarea interrumpida al reiniciar la aplicación" else "",
                state = state,
                stateFlow = MutableStateFlow(state),
                progress = saved.progress,
                canPause = false,
                canCancel = false,
                createdAt = saved.createdAt,
                startedAt = saved.createdAt,
                finishedAt = saved.finishedAt ?: if (interrupted) now else saved.createdAt,
                error = if (interrupted) "Tarea interrumpida al reiniciar la aplicación" else null,
                blockFinished = true
            )
            if (tasksMap.putIfAbsent(saved.id, task) == null) changed = true
        }
        if (changed) publish()
        _historyReady.value = true
    }

    fun enqueue(name: String = "", block: suspend () -> Unit): String {
        val id = name.ifBlank { newTaskId() }
        val handle = TaskHandle(this, id)
        val task = register(
            id = id,
            kind = TaskKind.ANALYSIS,
            title = id,
            detail = "",
            state = TaskState.PENDING,
            canPause = false,
            canCancel = true,
            onCancel = null,
            block = { block() }
        )
        launch(task, handle)
        return id
    }

    fun enqueueBlocking(name: String = "", block: () -> Unit): String =
        enqueue(name) { withContext(Dispatchers.Default) { block() } }

    fun start(
        kind: TaskKind,
        title: String,
        detail: String = "",
        canPause: Boolean = false,
        canCancel: Boolean = true,
        onCancel: (() -> Unit)? = null,
        block: (suspend (TaskHandle) -> Unit)? = null
    ): TaskHandle {
        val id = newTaskId()
        val handle = TaskHandle(this, id)
        val task = register(
            id = id,
            kind = kind,
            title = title,
            detail = detail,
            state = TaskState.PENDING,
            canPause = canPause,
            canCancel = canCancel,
            onCancel = onCancel,
            block = block
        )
        launch(task, handle)
        return handle
    }

    fun cancel(id: String): Boolean {
        val task = tasksMap[id] ?: return false
        if (!task.canCancel || task.state.isTerminal) return false
        synchronized(lock) {
            if (task.state.isTerminal) return false
            task.state = TaskState.CANCELLED
            task.finishedAt = System.currentTimeMillis()
            task.stateFlow.value = TaskState.CANCELLED
        }
        runCatching { task.onCancel?.invoke() }
        jobs.remove(id)?.cancel()
        publish()
        return true
    }

    fun cancelAll() {
        tasksMap.keys.forEach { id -> cancel(id) }
    }

    fun togglePause(id: String) {
        val task = tasksMap[id] ?: return
        when (task.state) {
            TaskState.RUNNING -> if (task.canPause) setState(task, TaskState.PAUSED)
            TaskState.PAUSED -> {
                setState(task, TaskState.RUNNING)
                if (task.blockFinished && task.block != null) completeHandle(id, null)
            }
            else -> Unit
        }
    }

    fun remove(id: String) {
        val task = tasksMap[id] ?: return
        if (!task.state.isTerminal && !cancel(id)) return
        tasksMap.remove(id)
        jobs.remove(id)?.cancel()
        publish()
    }

    fun clearFinished() {
        tasksMap.keys.filter { tasksMap[it]?.state?.isTerminal == true }.forEach { id ->
            tasksMap.remove(id)
            jobs.remove(id)?.cancel()
        }
        publish()
    }

    fun purgeCompleted() = clearFinished()

    suspend fun runNow(block: suspend () -> Unit): Boolean = try {
        block()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        false
    }

    internal suspend fun awaitActive(id: String) {
        val task = tasksMap[id] ?: throw TaskCancelledException()
        val state = task.stateFlow.first { it == TaskState.RUNNING || it.isTerminal }
        when (state) {
            TaskState.RUNNING -> Unit
            TaskState.FAILED -> throw TaskCancelledException(task.error)
            else -> throw TaskCancelledException()
        }
    }

    internal fun updateProgress(id: String, value: Float?, detail: String?) {
        val task = tasksMap[id] ?: return
        if (task.state.isTerminal) return
        synchronized(lock) {
            value?.let { task.progress = it.coerceIn(0f, 1f) }
            detail?.let { task.detail = it }
        }
        publish()
    }

    internal fun updateDetail(id: String, text: String) {
        val task = tasksMap[id] ?: return
        if (task.state.isTerminal) return
        synchronized(lock) { task.detail = text }
        publish()
    }

    internal fun completeHandle(id: String, detail: String?) {
        val task = tasksMap[id] ?: return
        if (task.state.isTerminal) return
        synchronized(lock) {
            detail?.takeIf { it.isNotBlank() }?.let { task.detail = it }
            task.state = TaskState.COMPLETED
            task.progress = 1f
            task.finishedAt = System.currentTimeMillis()
            task.stateFlow.value = TaskState.COMPLETED
        }
        publish()
    }

    internal fun failHandle(id: String, message: String?) {
        val task = tasksMap[id] ?: return
        if (task.state.isTerminal) return
        synchronized(lock) {
            task.state = TaskState.FAILED
            task.error = message ?: task.error ?: "Tarea fallida"
            task.finishedAt = System.currentTimeMillis()
            task.stateFlow.value = TaskState.FAILED
        }
        publish()
    }

    private fun register(
        id: String,
        kind: TaskKind,
        title: String,
        detail: String,
        state: TaskState,
        canPause: Boolean,
        canCancel: Boolean,
        onCancel: (() -> Unit)?,
        block: (suspend (TaskHandle) -> Unit)?
    ): MutableTask {
        val now = System.currentTimeMillis()
        val task = MutableTask(
            id = id,
            kind = kind,
            title = title,
            detail = detail,
            state = state,
            stateFlow = MutableStateFlow(state),
            canPause = canPause,
            canCancel = canCancel,
            createdAt = now,
            startedAt = if (state == TaskState.RUNNING) now else null,
            block = block,
            onCancel = onCancel
        )
        require(tasksMap.putIfAbsent(id, task) == null) { "Task id already exists: $id" }
        publish()
        return task
    }

    private fun launch(task: MutableTask, handle: TaskHandle) {
        val job = scope.launch(start = CoroutineStart.LAZY) {
            yield()
            execute(task, handle)
        }
        jobs[task.id] = job
        job.start()
    }

    private suspend fun execute(task: MutableTask, handle: TaskHandle) {
        try {
            semaphore.withPermit {
                if (task.state.isTerminal) return@withPermit
                setState(task, TaskState.RUNNING)
                val block = task.block
                if (block == null) {
                    task.stateFlow.first { it.isTerminal }
                } else {
                    block(handle)
                    task.blockFinished = true
                    if (task.state == TaskState.RUNNING) completeHandle(task.id, null)
                }
            }
        } catch (e: CancellationException) {
            if (!task.state.isTerminal) {
                synchronized(lock) {
                    task.state = TaskState.CANCELLED
                    task.finishedAt = System.currentTimeMillis()
                    task.stateFlow.value = TaskState.CANCELLED
                }
                publish()
            }
            throw e
        } catch (e: Throwable) {
            failHandle(task.id, "Tarea fallida (${e.javaClass.simpleName})")
        } finally {
            jobs.remove(task.id)
        }
    }

    private fun setState(task: MutableTask, state: TaskState) {
        synchronized(lock) {
            if (task.state.isTerminal || task.state == state) return
            task.state = state
            if (state == TaskState.RUNNING && task.startedAt == null) {
                task.startedAt = System.currentTimeMillis()
            }
            task.stateFlow.value = state
        }
        publish()
    }

    private fun publish() {
        val snapshot = synchronized(lock) {
            tasksMap.values.map { task ->
                TaskInfo(
                    id = task.id,
                    kind = task.kind,
                    title = task.title,
                    detail = task.detail,
                    state = task.state,
                    progress = task.progress,
                    canPause = task.canPause,
                    canCancel = task.canCancel,
                    createdAt = task.createdAt,
                    finishedAt = task.finishedAt,
                    error = task.error
                )
            }.sortedByDescending { it.createdAt }
        }
        _tasks.value = snapshot
        listeners.forEach { listener ->
            runCatching { listener(snapshot) }
        }
    }

    private fun newTaskId(): String = "task-${UUID.randomUUID()}"

    private fun MutableTask.toEntry(): TaskEntry = TaskEntry(
        id = id,
        status = state,
        createdAt = createdAt,
        startedAt = startedAt,
        finishedAt = finishedAt,
        error = error
    )

    companion object {
        private val sharedInstance: TaskCenter by lazy { TaskCenter() }

        fun shared(): TaskCenter = sharedInstance

        val tasks: Flow<List<TaskInfo>>
            get() = sharedInstance.taskFlow

        fun start(
            kind: TaskKind,
            title: String,
            detail: String = "",
            canPause: Boolean = false,
            canCancel: Boolean = true,
            onCancel: (() -> Unit)? = null,
            block: (suspend (TaskHandle) -> Unit)? = null
        ): TaskHandle = sharedInstance.start(
            kind = kind,
            title = title,
            detail = detail,
            canPause = canPause,
            canCancel = canCancel,
            onCancel = onCancel,
            block = block
        )

        fun cancel(id: String): Boolean = sharedInstance.cancel(id)

        fun togglePause(id: String) = sharedInstance.togglePause(id)

        fun remove(id: String) = sharedInstance.remove(id)

        fun clearFinished() = sharedInstance.clearFinished()
    }
}

fun taskCenterModule(maxConcurrent: Int = 2) = org.koin.dsl.module {
    single { TaskCenter(maxConcurrent) }
}
