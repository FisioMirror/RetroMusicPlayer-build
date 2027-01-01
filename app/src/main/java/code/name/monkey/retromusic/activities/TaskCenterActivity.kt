/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.activities

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.RecyclerView
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.ActivityTaskCenterBinding
import code.name.monkey.retromusic.databinding.ItemTaskBinding
import code.name.monkey.retromusic.extensions.retintPrimaryToAccent
import code.name.monkey.retromusic.service.tasks.TaskCenter
import code.name.monkey.retromusic.service.tasks.TaskInfo
import code.name.monkey.retromusic.service.tasks.TaskKind
import code.name.monkey.retromusic.service.tasks.TaskState
import kotlinx.coroutines.launch

/**
 * N13 — Centro de tareas: lista las operaciones largas registradas en [TaskCenter]
 * (análisis de audio, descargas de YouTube, modelos de IA) y permite pausar,
 * reanudar, cancelar o quitar del historial.
 */
class TaskCenterActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTaskCenterBinding
    private val adapter = TaskAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTaskCenterBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.retintPrimaryToAccent()

        setSupportActionBar(binding.toolbar)
        supportActionBar?.title = getString(R.string.task_center_title)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.rvTasks.adapter = adapter
        binding.btnClearFinished.setOnClickListener { TaskCenter.clearFinished() }
        binding.tvTaskSummary.text = getString(R.string.task_center_summary)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                TaskCenter.tasks.collect { tasks ->
                    adapter.submit(tasks)
                    binding.tvTaskEmpty.visibility =
                        if (tasks.isEmpty()) View.VISIBLE else View.GONE
                    binding.btnClearFinished.isEnabled = tasks.any { !it.isActive }
                }
            }
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    internal class TaskAdapter : RecyclerView.Adapter<TaskAdapter.TaskHolder>() {
        private val items = mutableListOf<TaskInfo>()

        fun submit(newItems: List<TaskInfo>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TaskHolder {
            val binding = ItemTaskBinding.inflate(
                LayoutInflater.from(parent.context), parent, false
            )
            return TaskHolder(binding)
        }

        override fun onBindViewHolder(holder: TaskHolder, position: Int) {
            holder.bind(items[position])
        }

        override fun getItemCount(): Int = items.size

        class TaskHolder(
            private val binding: ItemTaskBinding
        ) : RecyclerView.ViewHolder(binding.root) {

            fun bind(task: TaskInfo) {
                val context = binding.root.context
                binding.root.retintPrimaryToAccent()

                val status = context.getString(
                    when (task.state) {
                        TaskState.PENDING -> R.string.task_state_pending
                        TaskState.RUNNING -> R.string.task_state_running
                        TaskState.PAUSED -> R.string.task_state_paused
                        TaskState.COMPLETED -> R.string.task_state_completed
                        TaskState.FAILED -> R.string.task_state_failed
                        TaskState.CANCELLED -> R.string.task_state_cancelled
                    }
                )
                val kind = context.getString(
                    when (task.kind) {
                        TaskKind.ANALYSIS -> R.string.task_kind_analysis
                        TaskKind.DOWNLOAD -> R.string.task_kind_download
                        TaskKind.MODEL -> R.string.task_kind_model
                        TaskKind.DJ -> R.string.task_kind_dj
                        TaskKind.RECOMMENDATION -> R.string.task_kind_recommendation
                    }
                )
                binding.tvTaskTitle.text = task.title.ifBlank { kind }
                binding.tvTaskStatus.text = context.getString(
                    R.string.task_status_kind_format, kind, status
                )
                binding.tvTaskDetail.text = task.detail
                binding.tvTaskDetail.visibility =
                    if (task.detail.isBlank()) View.GONE else View.VISIBLE

                val progress = task.progress
                val showProgress = progress != null && task.state != TaskState.FAILED &&
                    task.state != TaskState.CANCELLED
                binding.progressTask.visibility = if (showProgress) View.VISIBLE else View.GONE
                if (showProgress) {
                    binding.progressTask.progress = ((progress ?: 0f) * 100).toInt().coerceIn(0, 100)
                }

                val active = task.isActive
                val showPause = active && task.canPause
                binding.btnTaskPause.visibility = if (showPause) View.VISIBLE else View.GONE
                if (showPause) {
                    binding.btnTaskPause.text = context.getString(
                        if (task.state == TaskState.PAUSED) R.string.task_action_resume
                        else R.string.task_action_pause
                    )
                    binding.btnTaskPause.setOnClickListener { TaskCenter.togglePause(task.id) }
                }

                val showCancel = active && task.canCancel
                binding.btnTaskCancel.visibility = if (showCancel) View.VISIBLE else View.GONE
                if (showCancel) {
                    binding.btnTaskCancel.setOnClickListener { TaskCenter.cancel(task.id) }
                }

                binding.btnTaskRemove.visibility = if (active) View.GONE else View.VISIBLE
                binding.btnTaskRemove.setOnClickListener { TaskCenter.remove(task.id) }
            }
        }
    }
}
