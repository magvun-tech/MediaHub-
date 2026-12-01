package ru.proektor.mediahub.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import ru.proektor.mediahub.R

class ChipAdapter(
    private val onClick: (String) -> Unit
) : RecyclerView.Adapter<ChipAdapter.Holder>() {

    private val items = ArrayList<String>()
    private var selected: String = ""

    fun submit(groups: List<String>, selectedGroup: String) {
        items.clear()
        items.addAll(groups)
        selected = selectedGroup
        notifyDataSetChanged()
    }

    fun select(group: String) {
        if (selected == group) return
        val previous = items.indexOf(selected)
        val next = items.indexOf(group)
        selected = group
        if (previous >= 0) notifyItemChanged(previous)
        if (next >= 0) notifyItemChanged(next)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_chip, parent, false) as TextView
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class Holder(view: TextView) : RecyclerView.ViewHolder(view) {
        fun bind(group: String) {
            val text = itemView as TextView
            text.text = group
            text.isSelected = group == selected
            text.setOnClickListener { onClick(group) }
        }
    }
}
