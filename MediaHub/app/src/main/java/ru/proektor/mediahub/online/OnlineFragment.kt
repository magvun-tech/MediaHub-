package ru.proektor.mediahub.online

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.launch
import ru.proektor.mediahub.PlayerActivity
import ru.proektor.mediahub.R

class OnlineFragment : Fragment() {

    private val repository by lazy { OnlineRepository() }

    private lateinit var query: EditText
    private lateinit var search: Button
    private lateinit var status: TextView
    private lateinit var empty: TextView
    private lateinit var list: RecyclerView
    private lateinit var adapter: OnlineAdapter

    private var busy = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_online, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        query = view.findViewById(R.id.query)
        search = view.findViewById(R.id.search)
        status = view.findViewById(R.id.status)
        empty = view.findViewById(R.id.empty)
        list = view.findViewById(R.id.list)

        adapter = OnlineAdapter(::openItem)
        list.layoutManager = LinearLayoutManager(requireContext())
        list.adapter = adapter

        search.setOnClickListener { startSearch() }
        query.setOnEditorActionListener { _, actionId, event ->
            val enter = event != null &&
                event.keyCode == KeyEvent.KEYCODE_ENTER &&
                event.action == KeyEvent.ACTION_DOWN

            if (actionId == EditorInfo.IME_ACTION_SEARCH || enter) {
                startSearch()
                true
            } else {
                false
            }
        }

        if (!OnlineConfig.Default.isConfigured) {
            showEmpty(getString(R.string.online_not_configured))
        }
    }

    private fun startSearch() {
        val text = query.text.toString().trim()
        if (text.isBlank()) {
            showEmpty(getString(R.string.online_no_query))
            return
        }
        if (!OnlineConfig.Default.isConfigured) {
            showEmpty(getString(R.string.online_not_configured))
            return
        }
        if (busy) return

        busy = true
        hideKeyboard()
        adapter.submit(emptyList())
        empty.visibility = View.GONE
        status.text = getString(R.string.online_searching)

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val items = repository.search(text)
                if (!isAdded) return@launch

                adapter.submit(items)
                status.text = getString(R.string.online_count, items.size)

                if (items.isEmpty()) {
                    showEmpty(getString(R.string.online_empty))
                } else {
                    empty.visibility = View.GONE
                    list.post { list.getChildAt(0)?.requestFocus() }
                }
            } catch (error: Exception) {
                if (isAdded) showError(error)
            } finally {
                busy = false
            }
        }
    }

    private fun openItem(item: OnlineItem) {
        if (busy) return

        busy = true
        status.text = getString(R.string.online_resolving)

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val stream = repository.resolve(item)
                if (!isAdded) return@launch
                startPlayer(item, stream)
                status.text = item.title
            } catch (error: Exception) {
                if (isAdded) showError(error)
            } finally {
                busy = false
            }
        }
    }

    private fun startPlayer(item: OnlineItem, stream: OnlineStream) {
        val headers = Bundle()
        stream.headers.forEach { (name, value) ->
            headers.putString(name, value)
        }

        startActivity(
            Intent(requireContext(), PlayerActivity::class.java)
                .putExtra(PlayerActivity.EXTRA_URL, stream.manifestUrl.toString())
                .putExtra(PlayerActivity.EXTRA_TITLE, item.title)
                .putExtra(PlayerActivity.EXTRA_KEY, "online:${item.id}")
                .putExtra(PlayerActivity.EXTRA_HEADERS, headers)
                .putExtra(PlayerActivity.EXTRA_TRANSIENT, true)
        )
    }

    private fun showError(error: Throwable) {
        status.text = ""
        showEmpty(getString(R.string.online_error, error.message ?: error.javaClass.simpleName))
    }

    private fun showEmpty(message: String) {
        empty.text = message
        empty.visibility = View.VISIBLE
    }

    private fun hideKeyboard() {
        val manager = requireContext().getSystemService(InputMethodManager::class.java)
        manager?.hideSoftInputFromWindow(query.windowToken, 0)
    }
}
