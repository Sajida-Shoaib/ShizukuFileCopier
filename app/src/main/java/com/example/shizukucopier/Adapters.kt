package com.example.shizukucopier

import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.shizukucopier.databinding.ItemFileBinding
import com.example.shizukucopier.databinding.ItemLogBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FileAdapter(
    private val showChecks: Boolean,
    private val isSelected: (FileItem) -> Boolean,
    private val onOpen: (FileItem) -> Unit,
    private val onToggle: (FileItem, Int) -> Unit
) : RecyclerView.Adapter<FileAdapter.VH>() {

    class VH(val vb: ItemFileBinding) : RecyclerView.ViewHolder(vb.root)

    private var items: List<FileItem> = emptyList()
    private val df = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

    fun submit(list: List<FileItem>) {
        items = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        return VH(ItemFileBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        val ctx = holder.vb.root.context
        holder.vb.ivIcon.setImageResource(if (item.isDir) R.drawable.ic_folder else R.drawable.ic_file)
        holder.vb.tvName.text = item.name
        val date = if (item.modified > 0) df.format(Date(item.modified)) else ""
        val first = if (item.isDir) ctx.getString(R.string.folder_label) else Formatter.formatFileSize(ctx, item.size)
        holder.vb.tvInfo.text = if (date.isEmpty()) first else "$first  •  $date"
        holder.vb.cbSelect.visibility = if (showChecks) android.view.View.VISIBLE else android.view.View.GONE
        holder.vb.cbSelect.isChecked = isSelected(item)

        holder.vb.root.setOnClickListener {
            val p = holder.bindingAdapterPosition
            if (p == RecyclerView.NO_POSITION) return@setOnClickListener
            val it2 = items[p]
            if (it2.isDir) onOpen(it2) else if (showChecks) onToggle(it2, p)
        }
        holder.vb.root.setOnLongClickListener {
            val p = holder.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION && showChecks) onToggle(items[p], p)
            true
        }
        holder.vb.cbSelect.setOnClickListener {
            val p = holder.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) onToggle(items[p], p)
        }
    }
}

class LogAdapter(private val lines: List<String>) : RecyclerView.Adapter<LogAdapter.VH>() {

    class VH(val vb: ItemLogBinding) : RecyclerView.ViewHolder(vb.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        return VH(ItemLogBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun getItemCount(): Int = lines.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.vb.tvLine.text = lines[position]
    }
}
