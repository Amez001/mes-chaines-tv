package com.meschaines.accueil

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Toutes les apps installées : ouvrir, ou choisir lesquelles vont sur l'accueil. */
class AllAppsActivity : ComponentActivity() {

    private lateinit var store: AppStore
    private lateinit var adapter: AppAdapter
    private var all: List<AppEntry> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_all_apps)
        store = AppStore(this)
        PhotoApi.cached(this)?.let { p -> PhotoApi.decode(p)?.let { findViewById<android.widget.ImageView>(R.id.photo).setImageBitmap(it) } }
        val grid = findViewById<RecyclerView>(R.id.grid)
        grid.layoutManager = GridLayoutManager(this, 5)
        adapter = AppAdapter(
            onOpen = { app ->
                if (app.special != null) openSpecial(app.special)
                else store.launchIntent(app.pkg)?.let { runCatching { startActivity(it) } }
            },
            onMenu = { app, pos ->
                if (app.special != null) return@AppAdapter
                store.toggle(app.pkg, all)
                val shown = store.shownPackages(all).contains(app.pkg)
                Toast.makeText(this, if (shown) "${app.label} ajoutée à l'accueil" else "${app.label} retirée de l'accueil", Toast.LENGTH_SHORT).show()
                render()
                grid.post { grid.findViewHolderForAdapterPosition(pos)?.itemView?.requestFocus() }
            },
            gridMode = true,
        )
        grid.adapter = adapter
        grid.itemAnimator = null
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            all = withContext(Dispatchers.IO) { store.installed() }.sortedBy { it.label.lowercase() }
            render()
        }
    }

    private fun render() {
        val shown = store.shownPackages(all).toSet()
        adapter.items = all.map { it.copy(visible = it.pkg in shown) } +
            AppStore.special(Special.SETTINGS) + AppStore.special(Special.AMAZON)
    }
}
