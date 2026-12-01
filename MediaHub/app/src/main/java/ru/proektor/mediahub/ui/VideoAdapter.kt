package ru.proektor.mediahub.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import ru.proektor.mediahub.R
import ru.proektor.mediahub.data.Video
import ru.proektor.mediahub.util.formatDuration
import ru.proektor.mediahub.util.formatSize

class VideoAdapter(
    private val onClick: (Video) -> Unit
) : RecyclerView.Adapter<VideoAdapter.Holder>() {

    private val items = ArrayList<Video>()

    init {
        setHasStableIds(true)
    }

    fun submit(videos: List<Video>) {
        items.clear()
        items.addAll(videos)
        notifyDataSetChanged()
    }

    override fun getItemId(position: Int): Long = items[position].uri.hashCode().toLong()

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

        fun bind(video: Video) {
            name.text = video.title
            duration.text = if (video.duration > 0) {
                formatDuration(video.duration)
            } else {
                formatSize(video.size)
            }
            itemView.setOnClickListener { onClick(video) }
        }
    }
}
