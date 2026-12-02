package ru.proektor.mediahub.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import ru.proektor.mediahub.R

class ChipAdapter<T>(
    private val label: (T) -> String,
    private val onClick: (T) -> Unit
) : RecyclerView.Adapter<ChipAdapter<T>.Holder>() {

    private val items = ArrayList<T>()
    private var selected: T? = null

    fun submit(values: List<T>, selectedValue: T?) {
        items.clear()
        items.addAll(values)
        selected = selectedValue
        notifyDataSetChanged()
    }

    fun select(value: T) {
        if (selected == value) return
        val previous = items.indexOf(selected)
        val next = items.indexOf(value)
        selected = value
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
        fun bind(item: T) {
            val text = itemView as TextView
            text.text = label(item)
            text.isSelected = item == selected
            text.setOnClickListener { onClick(item) }
        }
    }
}
