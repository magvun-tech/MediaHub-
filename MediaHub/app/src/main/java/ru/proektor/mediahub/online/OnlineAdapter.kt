package ru.proektor.mediahub.online

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import ru.proektor.mediahub.R

class OnlineAdapter(
    private val onClick: (OnlineItem) -> Unit
) : RecyclerView.Adapter<OnlineAdapter.Holder>() {

    private val items = ArrayList<OnlineItem>()

    init {
        setHasStableIds(true)
    }

    fun submit(values: List<OnlineItem>) {
        items.clear()
        items.addAll(values)
        notifyDataSetChanged()
    }

    override fun getItemId(position: Int): Long = items[position].id.hashCode().toLong()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_online, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val title: TextView = view.findViewById(R.id.title)
        private val meta: TextView = view.findViewById(R.id.meta)

        fun bind(item: OnlineItem) {
            title.text = item.title
            meta.text = listOfNotNull(item.year, item.pageUrl.host).joinToString(" · ")
            itemView.setOnClickListener { onClick(item) }
        }
    }
}
