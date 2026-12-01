package ru.proektor.mediahub.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import ru.proektor.mediahub.R
import ru.proektor.mediahub.data.FileEntry
import ru.proektor.mediahub.data.FileKind

class FileAdapter(
    private val onClick: (FileEntry) -> Unit,
    private val onLongClick: (FileEntry) -> Unit
) : RecyclerView.Adapter<FileAdapter.Holder>() {

    private val items = ArrayList<FileEntry>()

    init {
        setHasStableIds(true)
    }

    fun submit(entries: List<FileEntry>) {
        items.clear()
        items.addAll(entries)
        notifyDataSetChanged()
    }

    override fun getItemId(position: Int): Long = items[position].path.hashCode().toLong()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_file, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val icon: ImageView = view.findViewById(R.id.icon)
        private val name: TextView = view.findViewById(R.id.name)
        private val meta: TextView = view.findViewById(R.id.meta)

        fun bind(entry: FileEntry) {
            icon.setImageResource(
                when (entry.kind) {
                    FileKind.VOLUME -> R.drawable.ic_storage
                    FileKind.FOLDER -> R.drawable.ic_folder
                    FileKind.VIDEO -> R.drawable.ic_play
                }
            )
            name.text = entry.name
            meta.text = entry.detail.ifBlank {
                when (entry.kind) {
                    FileKind.VOLUME -> itemView.context.getString(R.string.files_storage)
                    FileKind.FOLDER -> itemView.context.getString(R.string.files_folder)
                    FileKind.VIDEO -> ""
                }
            }

            itemView.setOnClickListener { onClick(entry) }
            itemView.setOnLongClickListener {
                if (entry.kind != FileKind.VIDEO) return@setOnLongClickListener false
                onLongClick(entry)
                true
            }
        }
    }
}
