package com.tailortwins.viste.ui.studio

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.tailortwins.viste.R
import com.tailortwins.viste.databinding.ItemWorkTaskBinding
import com.tailortwins.viste.model.WorkTask
import com.tailortwins.viste.util.FormatUtils

class WorkTaskAdapter(
    private val onEditTask: (WorkTask) -> Unit,
    private val onAdvanceStage: (WorkTask) -> Unit,
    private val onMarkComplete: (WorkTask) -> Unit
) : RecyclerView.Adapter<WorkTaskAdapter.TaskViewHolder>() {

    private val items = mutableListOf<WorkTask>()

    fun submitList(newItems: List<WorkTask>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TaskViewHolder {
        val binding = ItemWorkTaskBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return TaskViewHolder(binding)
    }

    override fun onBindViewHolder(holder: TaskViewHolder, position: Int) = holder.bind(items[position])

    override fun getItemCount(): Int = items.size

    inner class TaskViewHolder(private val binding: ItemWorkTaskBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(task: WorkTask) {
            val ctx = binding.root.context
            binding.tvTaskTitle.text = "${task.garmentType.ifBlank { "Tailoring Job" }} • ${task.customerName.ifBlank { "Studio" }}"

            val staffLabel = if (task.assignedStaffName.isNotBlank()) " • Staff: ${task.assignedStaffName}" else ""
            val overdue = !task.isCompleted() && task.dueDate in 1 until System.currentTimeMillis()
            val overdueTag = if (overdue) " [OVERDUE]" else ""
            binding.tvTaskStageAndDue.text =
                "Stage: ${task.stage} (${task.status}) • Due: ${FormatUtils.formatDate(task.dueDate)}$staffLabel$overdueTag"

            if (task.notes.isNotBlank()) {
                binding.tvTaskNotes.visibility = View.VISIBLE
                binding.tvTaskNotes.text = task.notes
            } else {
                binding.tvTaskNotes.visibility = View.GONE
            }

            val (bg, fg) = when (task.priority.lowercase()) {
                "high" -> R.color.status_error_bg to R.color.status_error
                "low" -> R.color.status_success_bg to R.color.status_success
                else -> R.color.status_warning_bg to R.color.status_warning
            }
            binding.tvTaskPriority.text = task.priority.uppercase()
            binding.tvTaskPriority.setBackgroundColor(ContextCompat.getColor(ctx, bg))
            binding.tvTaskPriority.setTextColor(ContextCompat.getColor(ctx, fg))

            val progress = when {
                task.isCompleted() -> 100
                task.stage.equals("Cutting", true) -> 25
                task.stage.equals("Stitching", true) -> 50
                task.stage.equals("Trial", true) -> 70
                task.stage.equals("Alteration", true) -> 80
                task.stage.equals("Finishing", true) -> 90
                task.stage.equals("Ready", true) -> 95
                else -> 35
            }
            binding.progressTaskStage.progress = progress

            binding.btnAdvanceStage.isEnabled = !task.isCompleted()
            binding.btnMarkComplete.text = if (task.isCompleted()) "Completed" else "Mark Done"
            binding.btnMarkComplete.isEnabled = !task.isCompleted()

            binding.root.setOnClickListener { onEditTask(task) }
            binding.btnAdvanceStage.setOnClickListener { onAdvanceStage(task) }
            binding.btnMarkComplete.setOnClickListener { onMarkComplete(task) }
        }
    }
}
