package code.name.monkey.retromusic.service.tasks

import code.name.monkey.retromusic.repository.AppActivityKind
import code.name.monkey.retromusic.repository.AppActivityRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class TaskResultRecorder(private val repository: AppActivityRepository) {
    private val scope = CoroutineScope(Dispatchers.IO)

    fun record(kind: AppActivityKind, title: String, detail: String) {
        scope.launch {
            runCatching { repository.record(kind, title, detail) }
        }
    }
}
