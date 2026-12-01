package ru.proektor.mediahub.ui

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
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.proektor.mediahub.R
import ru.proektor.mediahub.data.AppEntry
import ru.proektor.mediahub.data.MediaRepository

class AppsFragment : Fragment() {

    private lateinit var adapter: AppAdapter
    private lateinit var empty: TextView

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_apps, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        empty = view.findViewById(R.id.empty)
        val list = view.findViewById<RecyclerView>(R.id.list)
        list.layoutManager = GridLayoutManager(requireContext(), 5)
        adapter = AppAdapter { app -> launch(app) }
        list.adapter = adapter

        view.findViewById<ImageButton>(R.id.refresh).setOnClickListener { load() }
        load()
    }

    private fun load() {
        viewLifecycleOwner.lifecycleScope.launch {
            val apps = withContext(Dispatchers.IO) {
                MediaRepository.loadApps(requireContext())
            }
            adapter.submit(apps)
            empty.visibility = if (apps.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun launch(app: AppEntry) {
        val intent = requireContext().packageManager.getLaunchIntentForPackage(app.packageName)
        if (intent == null) {
            Toast.makeText(requireContext(), app.label, Toast.LENGTH_SHORT).show()
        } else {
            startActivity(intent)
        }
    }
}
