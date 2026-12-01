package ru.proektor.mediahub.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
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

class IptvFragment : Fragment() {

    private lateinit var prefs: Prefs
    private lateinit var channelAdapter: ChannelAdapter
    private lateinit var chipAdapter: ChipAdapter
    private lateinit var count: TextView
    private lateinit var empty: TextView

    private var allChannels: List<Channel> = emptyList()
    private var favorites: Set<String> = emptySet()
    private var groups: List<String> = listOf(ALL, FAVORITES)
    private var selectedGroup: String = ALL

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_iptv, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = Prefs(requireContext())

        count = view.findViewById(R.id.count)
        empty = view.findViewById(R.id.empty)

        val list = view.findViewById<RecyclerView>(R.id.list)
        list.layoutManager = GridLayoutManager(requireContext(), 4)
        channelAdapter = ChannelAdapter(
            onClick = { openPlayer(it) },
            onLongClick = { toggleFavorite(it) }
        )
        list.adapter = channelAdapter

        val chips = view.findViewById<RecyclerView>(R.id.chips)
        chips.layoutManager =
            LinearLayoutManager(requireContext(), RecyclerView.HORIZONTAL, false)
        chipAdapter = ChipAdapter { group ->
            selectedGroup = group
            chipAdapter.select(group)
            render()
        }
        chips.adapter = chipAdapter

        view.findViewById<ImageButton>(R.id.refresh).setOnClickListener { loadPlaylist() }

        allChannels = prefs.loadChannels()
        favorites = prefs.favorites()
        rebuildGroups()
        render()

        if (allChannels.isEmpty() && prefs.playlistUrl.isNotBlank()) {
            loadPlaylist()
        }
    }

    private fun loadPlaylist() {
        val url = prefs.playlistUrl.trim()
        if (url.isBlank()) {
            Toast.makeText(requireContext(), R.string.iptv_empty, Toast.LENGTH_SHORT).show()
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            count.text = getString(R.string.iptv_loading)
            runCatching {
                withContext(Dispatchers.IO) { MediaRepository.fetchPlaylist(url) }
            }.onSuccess { channels ->
                allChannels = channels
                prefs.saveChannels(channels)
                favorites = prefs.favorites()
                selectedGroup = ALL
                rebuildGroups()
                render()
            }.onFailure { error ->
                count.text = getString(R.string.iptv_error, error.message.orEmpty())
            }
        }
    }

    private fun rebuildGroups() {
        groups = buildList {
            add(ALL)
            add(FAVORITES)
            addAll(allChannels.map { it.group }.filter { it.isNotBlank() }.distinct().sorted())
        }
        chipAdapter.submit(groups, selectedGroup)
    }

    private fun render() {
        val filtered = when (selectedGroup) {
            ALL -> allChannels
            FAVORITES -> allChannels.filter { favorites.contains(it.id) }
            else -> allChannels.filter { it.group == selectedGroup }
        }

        channelAdapter.submit(filtered, favorites)
        count.text = getString(R.string.iptv_count, filtered.size)
        empty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        empty.text = when {
            allChannels.isEmpty() -> getString(R.string.iptv_empty)
            else -> getString(R.string.iptv_group_empty)
        }
    }

    private fun toggleFavorite(channel: Channel) {
        val added = prefs.toggleFavorite(channel.id)
        favorites = prefs.favorites()
        render()
        Toast.makeText(
            requireContext(),
            if (added) R.string.favorite_added else R.string.favorite_removed,
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun openPlayer(channel: Channel) {
        startActivity(
            Intent(requireContext(), PlayerActivity::class.java)
                .putExtra(PlayerActivity.EXTRA_URL, channel.url)
                .putExtra(PlayerActivity.EXTRA_TITLE, channel.name)
                .putExtra(PlayerActivity.EXTRA_KEY, channel.id)
        )
    }

    companion object {
        private const val ALL = "Все"
        private const val FAVORITES = "Избранное"
    }
}
