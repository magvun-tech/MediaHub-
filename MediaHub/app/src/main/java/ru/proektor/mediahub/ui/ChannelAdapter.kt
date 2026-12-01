package ru.proektor.mediahub.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load
import ru.proektor.mediahub.R
import ru.proektor.mediahub.data.Channel

class ChannelAdapter(
    private val onClick: (Channel) -> Unit,
    private val onLongClick: (Channel) -> Unit
) : RecyclerView.Adapter<ChannelAdapter.Holder>() {

    private val items = ArrayList<Channel>()
    private var favorites: Set<String> = emptySet()

    init {
        setHasStableIds(true)
    }

    fun submit(channels: List<Channel>, favoriteIds: Set<String>) {
        items.clear()
        items.addAll(channels)
        favorites = favoriteIds
        notifyDataSetChanged()
    }

    override fun getItemId(position: Int): Long = items[position].id.hashCode().toLong()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_channel, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val logo: ImageView = view.findViewById(R.id.logo)
        private val name: TextView = view.findViewById(R.id.name)
        private val star: TextView = view.findViewById(R.id.star)

        fun bind(channel: Channel) {
            name.text = channel.name
            star.visibility = if (favorites.contains(channel.id)) View.VISIBLE else View.GONE

            if (channel.logo.isNullOrBlank()) {
                logo.setImageResource(R.drawable.ic_tv)
            } else {
                logo.load(channel.logo) {
                    placeholder(R.drawable.ic_tv)
                    error(R.drawable.ic_tv)
                    crossfade(false)
                }
            }

            itemView.setOnClickListener { onClick(channel) }
            itemView.setOnLongClickListener {
                onLongClick(channel)
                true
            }
        }
    }
}
