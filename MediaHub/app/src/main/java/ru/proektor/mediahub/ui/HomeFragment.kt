package ru.proektor.mediahub.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.proektor.mediahub.PlayerActivity
import ru.proektor.mediahub.R
import ru.proektor.mediahub.data.Channel
import ru.proektor.mediahub.data.MediaRepository
import ru.proektor.mediahub.data.Prefs
import ru.proektor.mediahub.data.Video

class HomeFragment : Fragment() {

    private lateinit var prefs: Prefs
    private lateinit var channelAdapter: ChannelAdapter
    private lateinit var resumeAdapter: ResumeAdapter
    private lateinit var videoAdapter: VideoAdapter

    private lateinit var resumeSection: View
    private lateinit var channelsSection: View
    private lateinit var filesSection: View
    private lateinit var greeting: TextView

    private var channels: List<Channel> = emptyList()
    private var adultChannelIds: Set<String> = emptySet()
    private var adultPlaylistIds: Set<String> = emptySet()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_home, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = Prefs(requireContext())

        resumeSection = view.findViewById(R.id.resumeSection)
        channelsSection = view.findViewById(R.id.channelsSection)
        filesSection = view.findViewById(R.id.filesSection)
        greeting = view.findViewById(R.id.greeting)

        channelAdapter = ChannelAdapter(
            onClick = { openPlayer(it.url, it.name, it.id) },
            onLongClick = { channel ->
                val added = prefs.toggleFavorite(channel.id)
                channelAdapter.submit(channels, prefs.favorites())
                Toast.makeText(
                    requireContext(),
                    if (added) R.string.favorite_added else R.string.favorite_removed,
                    Toast.LENGTH_SHORT
                ).show()
            }
        )

        resumeAdapter = ResumeAdapter { item ->
            openPlayer(item.url, item.title, item.key)
        }

        videoAdapter = VideoAdapter { video ->
            openPlayer(video.uri, video.title, videoKey(video))
        }

        setupRow(view.findViewById(R.id.resumeList), resumeAdapter)
        setupRow(view.findViewById(R.id.channelsList), channelAdapter)
        setupRow(view.findViewById(R.id.filesList), videoAdapter)

        refreshAdultChannelIds()
        load()
    }

    override fun onResume() {
        super.onResume()
        if (::prefs.isInitialized) refreshResume()
    }

    private fun setupRow(recyclerView: RecyclerView, adapter: RecyclerView.Adapter<*>) {
        recyclerView.layoutManager =
            LinearLayoutManager(requireContext(), RecyclerView.HORIZONTAL, false)
        recyclerView.adapter = adapter
    }

    private fun load() {
        viewLifecycleOwner.lifecycleScope.launch {
            val allChannels = prefs.loadChannels()
            adultPlaylistIds = prefs.playlists.filter { it.adult }.map { it.id }.toSet()
            adultChannelIds = allChannels
                .filter { it.playlistId in adultPlaylistIds || CategoryCatalog.isAdult(it.groups) }
                .map { it.id }
                .toSet()
            channels = allChannels
                .filterNot { it.id in adultChannelIds || it.playlistId in adultPlaylistIds }
                .take(12)
            channelsSection.visibility = if (channels.isEmpty()) View.GONE else View.VISIBLE
            channelAdapter.submit(channels, prefs.favorites())

            refreshResume()

            val videos = withContext(Dispatchers.IO) {
                MediaRepository.loadVideos(requireContext())
            }.take(12)
            filesSection.visibility = if (videos.isEmpty()) View.GONE else View.VISIBLE
            videoAdapter.submit(videos)

            val empty = channels.isEmpty() && videos.isEmpty() && prefs.resumeItems().isEmpty()
            greeting.visibility = if (empty) View.VISIBLE else View.GONE
        }
    }

    private fun refreshAdultChannelIds() {
        adultPlaylistIds = prefs.playlists.filter { it.adult }.map { it.id }.toSet()
        adultChannelIds = prefs.loadChannels()
            .filter { it.playlistId in adultPlaylistIds || CategoryCatalog.isAdult(it.groups) }
            .map { it.id }
            .toSet()
    }

    private fun refreshResume() {
        val resume = prefs.resumeItems()
            .filterNot { item ->
                item.key in adultChannelIds ||
                    adultPlaylistIds.any { item.key.startsWith("$it:") }
            }
            .take(12)
        resumeAdapter.submit(resume)
        resumeSection.visibility = if (resume.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun openPlayer(url: String, title: String, key: String) {
        startActivity(
            Intent(requireContext(), PlayerActivity::class.java)
                .putExtra(PlayerActivity.EXTRA_URL, url)
                .putExtra(PlayerActivity.EXTRA_TITLE, title)
                .putExtra(PlayerActivity.EXTRA_KEY, key)
        )
    }

    private fun videoKey(video: Video): String = "video:${video.uri}"
}
