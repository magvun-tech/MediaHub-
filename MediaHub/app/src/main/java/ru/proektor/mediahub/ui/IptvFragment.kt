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
import kotlinx.coroutines.launch
import ru.proektor.mediahub.PlayerActivity
import ru.proektor.mediahub.R
import ru.proektor.mediahub.data.Channel
import ru.proektor.mediahub.data.Playlist
import ru.proektor.mediahub.data.PlaylistLoader
import ru.proektor.mediahub.data.Prefs
import java.util.Locale

class IptvFragment : Fragment() {

    private lateinit var prefs: Prefs
    private lateinit var channelAdapter: ChannelAdapter
    private lateinit var sourceAdapter: ChipAdapter<Source>
    private lateinit var categoryAdapter: ChipAdapter<String>
    private lateinit var sourceChips: RecyclerView
    private lateinit var categoryChips: RecyclerView
    private lateinit var sourceLabel: TextView
    private lateinit var categoryLabel: TextView
    private lateinit var count: TextView
    private lateinit var empty: TextView

    private var playlists: List<Playlist> = emptyList()
    private var adultPlaylistIds: Set<String> = emptySet()
    private var allChannels: List<Channel> = emptyList()
    private var favorites: Set<String> = emptySet()
    private var sources: List<Source> = emptyList()
    private var categories: List<String> = listOf(ALL, FAVORITES)
    private var selectedSourceId: String = ""
    private var selectedCategory: String = ALL
    private var loading = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_iptv, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = Prefs(requireContext())
        playlists = prefs.playlists
        adultPlaylistIds = playlists.filter { it.adult }.map { it.id }.toSet()

        count = view.findViewById(R.id.count)
        empty = view.findViewById(R.id.empty)
        categoryLabel = view.findViewById(R.id.categoryLabel)
        sourceLabel = view.findViewById(R.id.sourceLabel)

        val list = view.findViewById<RecyclerView>(R.id.list)
        list.layoutManager = GridLayoutManager(requireContext(), 4)
        channelAdapter = ChannelAdapter(
            onClick = { openPlayer(it) },
            onLongClick = { toggleFavorite(it) }
        )
        list.adapter = channelAdapter

        categoryChips = view.findViewById(R.id.categoryChips)
        categoryChips.layoutManager =
            LinearLayoutManager(requireContext(), RecyclerView.HORIZONTAL, false)
        categoryAdapter = ChipAdapter<String>({ it }, { category ->
            selectedCategory = category
            categoryAdapter.select(category)
            render()
        })
        categoryChips.adapter = categoryAdapter

        sourceChips = view.findViewById(R.id.sourceChips)
        sourceChips.layoutManager =
            LinearLayoutManager(requireContext(), RecyclerView.HORIZONTAL, false)
        sourceAdapter = ChipAdapter<Source>({ it.label }, { source -> selectSource(source.id) })
        sourceChips.adapter = sourceAdapter

        view.findViewById<ImageButton>(R.id.refresh).setOnClickListener { loadPlaylists() }

        allChannels = prefs.loadChannels()
        favorites = prefs.favorites()
        setupSources()
        rebuildCategories()
        render()

        if (allChannels.isEmpty() && playlists.isNotEmpty()) {
            loadPlaylists()
        }
    }

    private fun setupSources() {
        sources = buildList {
            add(Source("", getString(R.string.iptv_all_playlists)))
            playlists.forEach { playlist ->
                val label = if (playlist.adult) {
                    getString(R.string.settings_playlist_adult_badge, playlist.name)
                } else {
                    playlist.name
                }
                add(Source(playlist.id, label))
            }
        }

        val showSources = playlists.size > 1
        sourceChips.visibility = if (showSources) View.VISIBLE else View.GONE
        sourceLabel.visibility = if (showSources) View.VISIBLE else View.GONE
        if (!showSources) selectedSourceId = ""
        if (sources.none { it.id == selectedSourceId }) selectedSourceId = ""

        val selected = sources.firstOrNull { it.id == selectedSourceId } ?: sources.first()
        sourceAdapter.submit(sources, selected)
    }

    private fun selectSource(sourceId: String) {
        if (selectedSourceId == sourceId) return
        selectedSourceId = sourceId
        selectedCategory = ALL
        val selected = sources.firstOrNull { it.id == sourceId } ?: sources.first()
        sourceAdapter.select(selected)
        rebuildCategories()
        render()
        categoryChips.scrollToPosition(0)
    }

    private fun scopedChannels(): List<Channel> =
        if (selectedSourceId.isBlank()) {
            allChannels
        } else {
            allChannels.filter { it.playlistId == selectedSourceId }
        }

    private fun visibleChannels(): List<Channel> {
        val scoped = scopedChannels()
        return if (selectedSourceId.isBlank()) {
            scoped.distinctBy { it.url }
        } else {
            scoped
        }
    }

    private fun rebuildCategories() {
        val visible = visibleChannels()
        val normal = visible.filterNot { isAdult(it) }
        val labels = buildList {
            addAll(
                normal.flatMap { channel ->
                    channel.groups.flatMap { CategoryCatalog.labels(it) }
                }
            )
            if (visible.any { isAdult(it) }) add(CategoryCatalog.ADULT)
        }
        val categories = buildList {
            add(ALL)
            add(FAVORITES)
            addAll(CategoryCatalog.sorted(labels))
        }
        this.categories = categories
        if (selectedCategory !in categories) selectedCategory = ALL
        categoryAdapter.submit(categories, selectedCategory)
    }

    private fun render() {
        val base = visibleChannels()
        val filtered = when (selectedCategory) {
            CategoryCatalog.ADULT -> base.filter { isAdult(it) }
            ALL -> base.filterNot { isAdult(it) }
            FAVORITES -> base.filterNot { isAdult(it) }.filter { favorites.contains(it.id) }
            else -> base.filterNot { isAdult(it) }.filter { channel ->
                channel.groups.any { selectedCategory in CategoryCatalog.labels(it) }
            }
        }.sortedBy { it.name.lowercase(Locale.ROOT) }

        channelAdapter.submit(filtered, favorites)
        count.text = getString(R.string.iptv_count, filtered.size)
        empty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        empty.text = when {
            playlists.isEmpty() -> getString(R.string.iptv_empty)
            allChannels.isEmpty() -> getString(R.string.iptv_empty)
            selectedCategory != CategoryCatalog.ADULT &&
                filtered.isEmpty() &&
                base.any { isAdult(it) } &&
                base.none { !isAdult(it) } -> getString(R.string.iptv_adult_hidden)
            else -> getString(R.string.iptv_group_empty)
        }

        val showCategories = playlists.isNotEmpty()
        categoryLabel.visibility = if (showCategories) View.VISIBLE else View.GONE
        categoryChips.visibility = if (showCategories) View.VISIBLE else View.GONE
    }

    private fun loadPlaylists() {
        if (loading) return
        if (playlists.isEmpty()) {
            Toast.makeText(requireContext(), R.string.iptv_no_playlists, Toast.LENGTH_SHORT).show()
            return
        }

        loading = true
        count.text = getString(R.string.iptv_loading)

        viewLifecycleOwner.lifecycleScope.launch {
            val cached = allChannels
            val results = PlaylistLoader.load(playlists)
            val loaded = results.any { it.error == null }
            val merged = PlaylistLoader.combine(results, cached)
            loading = false
            if (!isAdded) return@launch

            if (loaded) {
                allChannels = merged
                prefs.saveChannels(merged)
            }

            favorites = prefs.favorites()
            if (sources.none { it.id == selectedSourceId }) selectedSourceId = ""
            rebuildCategories()
            render()

            val failures = results.filter { it.error != null }
            if (failures.isNotEmpty()) {
                Toast.makeText(
                    requireContext(),
                    getString(
                        R.string.iptv_playlists_failed,
                        failures.joinToString { it.playlist.name }
                    ),
                    Toast.LENGTH_LONG
                ).show()
            }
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

    private fun isAdult(channel: Channel): Boolean =
        channel.playlistId in adultPlaylistIds || CategoryCatalog.isAdult(channel.groups)

    private fun openPlayer(channel: Channel) {
        startActivity(
            Intent(requireContext(), PlayerActivity::class.java)
                .putExtra(PlayerActivity.EXTRA_URL, channel.url)
                .putExtra(PlayerActivity.EXTRA_TITLE, channel.name)
                .putExtra(PlayerActivity.EXTRA_KEY, channel.id)
        )
    }

    private data class Source(val id: String, val label: String)

    companion object {
        private const val ALL = "Все"
        private const val FAVORITES = "Избранное"
    }
}
