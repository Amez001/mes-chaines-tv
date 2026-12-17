package com.meschaines.tv

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var repo: Repository
    private lateinit var categoriesView: RecyclerView
    private lateinit var channelsView: RecyclerView
    private lateinit var title: TextView
    private lateinit var status: TextView
    private lateinit var empty: TextView
    private lateinit var loading: ProgressBar
    private lateinit var search: EditText

    private lateinit var categoryAdapter: CategoryAdapter
    private lateinit var channelAdapter: ChannelAdapter

    private val categories = Category.ALL
    private var current = -1
    private var allChannels: List<Channel> = emptyList()
    private var favUrls: Set<String> = emptySet()
    private var loadJob: Job? = null
    private var checking: String? = null
    private var focusJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        repo = Repository(applicationContext)

        categoriesView = findViewById(R.id.categories)
        channelsView = findViewById(R.id.channels)
        title = findViewById(R.id.title)
        status = findViewById(R.id.status)
        empty = findViewById(R.id.empty)
        loading = findViewById(R.id.loading)
        search = findViewById(R.id.search)

        refreshFavs()

        categoryAdapter = CategoryAdapter(categories,
            onFocus = { pos ->
                // Petit délai pour ne pas charger chaque catégorie survolée.
                focusJob?.cancel()
                focusJob = lifecycleScope.launch { delay(350); selectCategory(pos) }
            },
            onClick = { pos ->
                focusJob?.cancel()
                if (pos == current && allChannels.isEmpty() && !categories[pos].isFavorites) loadCategory(pos, true)
                else selectCategory(pos)
                channelsView.post { channelsView.getChildAt(0)?.requestFocus() }
            })
        categoriesView.layoutManager = LinearLayoutManager(this)
        categoriesView.adapter = categoryAdapter

        channelAdapter = ChannelAdapter(
            onClick = { pos -> play(pos) },
            onLongClick = { pos -> toggleFavorite(pos) },
            isFav = { it.url in favUrls },
        )
        channelsView.layoutManager = GridLayoutManager(this, 5)
        channelsView.adapter = channelAdapter
        channelsView.itemAnimator = null

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) = applyFilter()
        })
        search.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0)
                channelsView.post { channelsView.getChildAt(0)?.requestFocus() }
                true
            } else false
        }

        val start = if (favUrls.isNotEmpty()) 0 else 1
        selectCategory(start)
        categoriesView.post {
            categoriesView.findViewHolderForAdapterPosition(categoryAdapter.rowOf(start))?.itemView?.requestFocus()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshFavs()
        if (current >= 0 && categories[current].isFavorites) loadCategory(current, false)
        else channelAdapter.notifyDataSetChanged()
    }

    private fun refreshFavs() {
        favUrls = Favorites.list(this).map { it.url }.toSet()
    }

    private fun selectCategory(pos: Int) {
        if (pos < 0 || pos == current) return
        current = pos
        categoryAdapter.selected = pos
        search.setText("")
        loadCategory(pos, false)
    }

    private fun loadCategory(pos: Int, force: Boolean) {
        val cat = categories[pos]
        title.text = "${cat.icon}  ${cat.label}"
        loadJob?.cancel()
        loading.visibility = View.VISIBLE
        empty.visibility = View.GONE
        status.text = "Chargement…"
        if (!cat.isFavorites) channelAdapter.submit(emptyList())
        loadJob = lifecycleScope.launch {
            val result = repo.load(cat, force)
            if (current != pos) return@launch
            loading.visibility = View.GONE
            result.onSuccess { list ->
                allChannels = list
                applyFilter()
                if (!cat.isFavorites) {
                    Health.checkAll(applicationContext, list) { done, total ->
                        if (current != pos) return@checkAll
                        checking = if (done < total) "Vérification des chaînes… $done / $total" else null
                        if (done == total) refreshKeepingFocus() else updateStatus()
                    }
                    checking = null
                    updateStatus()
                }
            }.onFailure {
                allChannels = emptyList()
                channelAdapter.submit(emptyList())
                status.text = ""
                empty.text = "Impossible de charger les chaînes.\nVérifie la connexion internet puis réessaie (bouton OK sur la catégorie)."
                empty.visibility = View.VISIBLE
            }
        }
    }

    private var hiddenCount = 0

    /** Chaînes affichées : on masque celles qui ne répondent pas, sauf les favoris. */
    private fun visibleChannels(): List<Channel> {
        val cat = categories.getOrNull(current)
        val alive = if (cat?.isFavorites == true) allChannels
        else allChannels.filter { Health.cached(this, it.url) != false || it.url in favUrls }
        hiddenCount = allChannels.size - alive.size
        val q = search.text.toString().trim()
        return if (q.isEmpty()) alive else alive.filter { it.name.contains(q, ignoreCase = true) }
    }

    private fun refreshKeepingFocus() {
        val focused = currentFocus?.let { channelsView.findContainingItemView(it) }
        val pos = focused?.let { channelsView.getChildAdapterPosition(it) } ?: -1
        applyFilter()
        if (pos >= 0) channelsView.post {
            val p = pos.coerceAtMost(channelAdapter.itemCount - 1)
            if (p >= 0) {
                channelsView.scrollToPosition(p)
                channelsView.post { channelsView.findViewHolderForAdapterPosition(p)?.itemView?.requestFocus() }
            }
        }
    }

    private fun updateStatus() {
        val q = search.text.toString().trim()
        val n = channelAdapter.itemCount
        val base = if (q.isNotEmpty()) "$n résultat(s) pour « $q »" else "$n chaîne(s)"
        status.text = listOfNotNull(
            base,
            hiddenCount.takeIf { it > 0 }?.let { "$it hors ligne masquée(s)" },
            checking,
        ).joinToString("  ·  ")
    }

    private fun applyFilter() {
        val q = search.text.toString().trim()
        val list = visibleChannels()
        channelAdapter.submit(list)
        val cat = categories.getOrNull(current) ?: return
        updateStatus()
        if (list.isEmpty()) {
            empty.text = when {
                q.isNotEmpty() -> "Aucune chaîne trouvée."
                cat.isFavorites -> "Aucun favori pour l'instant.\nFais un appui long sur OK sur une chaîne pour l'ajouter."
                else -> "Aucune chaîne disponible."
            }
            empty.visibility = View.VISIBLE
        } else {
            empty.visibility = View.GONE
        }
    }

    private fun play(pos: Int) {
        val list = channelAdapter.items
        if (pos !in list.indices) return
        PlayerQueue.channels = list
        PlayerQueue.index = pos
        startActivity(Intent(this, PlayerActivity::class.java))
    }

    private fun toggleFavorite(pos: Int) {
        val ch = channelAdapter.items.getOrNull(pos) ?: return
        val added = Favorites.toggle(this, ch)
        refreshFavs()
        Toast.makeText(this, if (added) "★ ${ch.name} ajoutée aux favoris" else "${ch.name} retirée des favoris", Toast.LENGTH_SHORT).show()
        if (categories[current].isFavorites) {
            allChannels = Favorites.list(this)
            applyFilter()
        } else {
            channelAdapter.notifyItemChanged(pos)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val focused = currentFocus
        val inGrid = focused != null && channelsView.findContainingItemView(focused) != null
        if (keyCode == KeyEvent.KEYCODE_MENU && inGrid) {
            channelsView.getChildAdapterPosition(channelsView.findContainingItemView(focused!!)!!)
                .takeIf { it >= 0 }?.let { toggleFavorite(it) }
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && (inGrid || focused == search)) {
            categoriesView.findViewHolderForAdapterPosition(categoryAdapter.rowOf(current))?.itemView?.requestFocus()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
