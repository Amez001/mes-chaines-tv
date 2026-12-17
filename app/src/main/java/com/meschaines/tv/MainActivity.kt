package com.meschaines.tv

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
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

    /** Moment du dernier ▲/▼ dans le menu : seul un vrai déplacement change de catégorie. */
    private var lastMenuKeyAt = 0L
    /** Chaîne à re-sélectionner (retour du lecteur ou réouverture de l'app). */
    private var pendingFocusUrl: String? = null
    private var returningFromPlayer = false
    /** Des chaînes mortes ont été trouvées pendant que tu naviguais : on les masque plus tard. */
    private var pendingHide = false
    private var hiddenCount = 0

    private val prefs by lazy { getSharedPreferences("ui", Context.MODE_PRIVATE) }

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
                if (SystemClock.uptimeMillis() - lastMenuKeyAt < 600) {
                    // Petit délai pour ne pas charger chaque catégorie survolée.
                    focusJob?.cancel()
                    focusJob = lifecycleScope.launch { delay(350); selectCategory(pos) }
                }
            },
            onClick = { pos ->
                focusJob?.cancel()
                if (pos == current && allChannels.isEmpty() && !categories[pos].isFavorites) loadCategory(pos, true)
                else selectCategory(pos)
                channelsView.post { focusChannel(0) }
            })
        categoriesView.layoutManager = LinearLayoutManager(this)
        categoriesView.adapter = categoryAdapter
        categoriesView.itemAnimator = null

        channelAdapter = ChannelAdapter(
            onClick = { pos -> play(pos) },
            onLongClick = { },
            isFav = { it.url in favUrls },
        )
        // On gère nous-mêmes les flèches dans la grille : en défilement rapide, la ligne
        // suivante n'est pas encore affichée et Android envoyait le focus dans le menu.
        channelsView.layoutManager = object : GridLayoutManager(this, SPAN) {
            override fun onInterceptFocusSearch(focused: View, direction: Int): View? {
                val item = findContainingItemView(focused) ?: return null
                val pos = getPosition(item)
                val count = itemCount
                val target = when (direction) {
                    View.FOCUS_DOWN -> if (pos + SPAN < count) pos + SPAN
                        else if (pos / SPAN < (count - 1) / SPAN) count - 1 else return focused
                    View.FOCUS_UP -> if (pos - SPAN >= 0) pos - SPAN else return null // vers la recherche
                    View.FOCUS_RIGHT -> if (pos % SPAN < SPAN - 1 && pos + 1 < count) pos + 1 else return focused
                    View.FOCUS_LEFT -> if (pos % SPAN > 0) pos - 1 else return currentCategoryView() ?: focused
                    else -> return null
                }
                findViewByPosition(target)?.let { return it }
                // Pas encore affichée : on fait défiler puis on donne le focus juste après.
                channelsView.scrollToPosition(target)
                channelsView.post { findViewByPosition(target)?.requestFocus() }
                return focused
            }
        }
        channelsView.adapter = channelAdapter
        channelsView.itemAnimator = null

        // Les chaînes mortes trouvées pendant la navigation sont masquées quand on quitte la grille.
        window.decorView.viewTreeObserver.addOnGlobalFocusChangeListener { _, newFocus ->
            if (pendingHide && newFocus != null && channelsView.findContainingItemView(newFocus) == null) {
                pendingHide = false
                applyFilter()
            }
        }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) = applyFilter()
        })
        search.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0)
                channelsView.post { focusChannel(0) }
                true
            } else false
        }

        // On reprend la dernière catégorie et la dernière chaîne regardée.
        val lastCat = categories.indexOfFirst { it.id == prefs.getString("last_cat", null) }
        val start = when {
            lastCat >= 0 -> lastCat
            else -> 0
        }
        pendingFocusUrl = prefs.getString("last_url", null)
        selectCategory(start)
        categoriesView.post { if (pendingFocusUrl == null) currentCategoryView()?.requestFocus() }
    }

    override fun onResume() {
        super.onResume()
        refreshFavs()
        if (!returningFromPlayer) return
        returningFromPlayer = false
        // Retour du lecteur : même catégorie, et focus sur la chaîne regardée en dernier.
        val url = PlayerQueue.channels.getOrNull(PlayerQueue.index)?.url
        url?.let { prefs.edit().putString("last_url", it).apply() }
        if (categories.getOrNull(current)?.isFavorites == true) {
            allChannels = Favorites.list(this)
            applyFilter()
        } else {
            channelAdapter.refreshFavMarks()
        }
        restoreFocus(url)
    }

    private fun refreshFavs() {
        favUrls = emptySet()
    }

    private fun currentCategoryView(): View? =
        categoriesView.findViewHolderForAdapterPosition(categoryAdapter.rowOf(current))?.itemView

    private fun focusChannel(pos: Int) {
        if (pos !in 0 until channelAdapter.itemCount) return
        channelsView.findViewHolderForAdapterPosition(pos)?.itemView?.let { it.requestFocus(); return }
        channelsView.scrollToPosition(pos)
        channelsView.post { channelsView.findViewHolderForAdapterPosition(pos)?.itemView?.requestFocus() }
    }

    /** Remet le focus sur la chaîne [url] si elle est dans la liste. @return true si trouvée. */
    private fun restoreFocus(url: String?): Boolean {
        val idx = channelAdapter.indexOfUrl(url)
        if (idx < 0) return false
        channelsView.post { focusChannel(idx) }
        return true
    }

    private fun selectCategory(pos: Int) {
        if (pos < 0 || pos == current) return
        current = pos
        categoryAdapter.selected = pos
        prefs.edit().putString("last_cat", categories[pos].id).apply()
        search.setText("")
        loadCategory(pos, false)
    }

    private fun loadCategory(pos: Int, force: Boolean) {
        val cat = categories[pos]
        title.text = "${cat.icon}  ${cat.label}"
        loadJob?.cancel()
        pendingHide = false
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
                pendingFocusUrl?.let { url ->
                    pendingFocusUrl = null
                    if (!restoreFocus(url)) currentCategoryView()?.requestFocus()
                }
                if (!cat.isFavorites) {
                    Health.checkAll(applicationContext, list) { done, total ->
                        if (current != pos) return@checkAll
                        checking = if (done < total) "Vérification des chaînes… $done / $total" else null
                        if (done == total) hideDeadChannels() else updateStatus()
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
                pendingFocusUrl = null
            }
        }
    }

    /** Masque les chaînes mortes, mais jamais sous ton curseur : on attend que tu quittes la grille. */
    private fun hideDeadChannels() {
        val inGrid = currentFocus?.let { channelsView.findContainingItemView(it) } != null
        if (inGrid) pendingHide = true else applyFilter()
    }

    /** Chaînes affichées : on masque celles qui ne répondent pas, sauf les favoris. */
    private fun visibleChannels(): List<Channel> {
        val cat = categories.getOrNull(current)
        val alive = if (cat?.isFavorites == true) allChannels
        else allChannels.filter { Health.cached(this, it.url) != false || it.url in favUrls }
        hiddenCount = allChannels.size - alive.size
        val q = search.text.toString().trim()
        return if (q.isEmpty()) alive else alive.filter { it.name.contains(q, ignoreCase = true) }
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
        returningFromPlayer = true
        prefs.edit().putString("last_url", list[pos].url).apply()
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
            channelsView.post { focusChannel(pos.coerceAtMost(channelAdapter.itemCount - 1)) }
        } else {
            channelAdapter.refreshFavMarks()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN &&
            (event.keyCode == KeyEvent.KEYCODE_DPAD_UP || event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN)
        ) {
            val f = currentFocus
            if (f != null && categoriesView.findContainingItemView(f) != null) lastMenuKeyAt = SystemClock.uptimeMillis()
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val focused = currentFocus
        val inGrid = focused != null && channelsView.findContainingItemView(focused) != null
        if (keyCode == KeyEvent.KEYCODE_BACK && (inGrid || focused == search)) {
            currentCategoryView()?.requestFocus()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    companion object {
        private const val SPAN = 5
    }
}
