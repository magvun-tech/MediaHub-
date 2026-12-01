package ru.proektor.mediahub.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import ru.proektor.mediahub.R
import ru.proektor.mediahub.data.ResumeItem
import ru.proektor.mediahub.util.formatDuration

class ResumeAdapter(
    private val onClick: (ResumeItem) -> Unit
) : RecyclerView.Adapter<ResumeAdapter.Holder>() {

    private val items = ArrayList<ResumeItem>()

    init {
        setHasStableIds(true)
    }

    fun submit(resume: List<ResumeItem>) {
        items.clear()
        items.addAll(resume)
        notifyDataSetChanged()
    }

    override fun getItemId(position: Int): Long = items[position].key.hashCode().toLong()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_video, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val name: TextView = view.findViewById(R.id.name)
        private val duration: TextView = view.findViewById(R.id.duration)

        fun bind(item: ResumeItem) {
            name.text = item.title
            duration.text = if (item.duration > 0) {
                "${formatDuration(item.position)} / ${formatDuration(item.duration)}"
            } else {
                formatDuration(item.position)
            }
            itemView.setOnClickListener { onClick(item) }
        }
    }
}
