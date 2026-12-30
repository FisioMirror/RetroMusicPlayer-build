/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.tasks

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

class TaskHistoryManager(context: Context, private val center: TaskCenter) {
    private val store = TaskSnapshotStore(context)
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val writes = Channel<List<TaskInfo>>(Channel.CONFLATED)
    @Volatile
    private var ready = false

    init {
        scope.launch {
            for (snapshot in writes) {
                runCatching { store.write(snapshot) }
            }
        }
        center.addListener { snapshot ->
            if (ready) writes.trySend(snapshot)
        }
        scope.launch {
            val restored = runCatching { store.read() }.getOrDefault(emptyList())
            center.restoreSnapshots(restored)
            ready = true
            writes.trySend(center.snapshot())
        }
    }
}
