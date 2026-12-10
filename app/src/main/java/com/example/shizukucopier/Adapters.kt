package com.example.shizukucopier

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.shizukucopier.databinding.ItemLogBinding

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
