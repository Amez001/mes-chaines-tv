package com.meschaines.accueil

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HomeActivity : ComponentActivity() {

    private lateinit var store: AppStore
    private lateinit var root: View
    private lateinit var photoView: ImageView
    private lateinit var appsView: RecyclerView
    private lateinit var appAdapter: AppAdapter
    private lateinit var hint: TextView

    private var allApps: List<AppEntry> = emptyList()
    private var weather: Weather? = null
    private var sport: List<SportCard> = emptyList()
    private var photo: DailyPhoto? = null
    private var tick: Job? = null

    private val cache by lazy { getSharedPreferences("cache", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)
        root = findViewById(android.R.id.content)
        store = AppStore(this)

        // Retour sur l'accueil : on reste ici.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { focusFirst() }
        })

        hint = findViewById(R.id.hint)
        photoView = findViewById(R.id.photo)
        appsView = findViewById(R.id.apps)
        appsView.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        appAdapter = AppAdapter(onOpen = ::open, onMenu = ::showAppMenu)
        appsView.adapter = appAdapter
        appsView.itemAnimator = null

        // Affichage immédiat depuis le cache, puis mise à jour en ligne.
        weather = cache.getString("weather", null)?.let { runCatching { WeatherApi.parse(it) }.getOrNull() }
        cache.getString("sport", null)?.let { runCatching { sport = decodeSport(it) } }
        photo = PhotoApi.cached(this)
        showPhoto()
        render()
    }

    override fun onResume() {
        super.onResume()
        refreshApps()
        hint.visibility = if (HomeRedirectService.isEnabled(this)) View.GONE else View.VISIBLE
        tick?.cancel()
        tick = lifecycleScope.launch {
            while (isActive) {
                refreshOnline()
                render()
                delay(60_000)
            }
        }
        if (appsView.findFocus() == null) focusFirst()
    }

    override fun onPause() {
        super.onPause()
        tick?.cancel()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Bouton Accueil : retour sur la première app.
        appsView.scrollToPosition(0)
        focusFirst()
    }

    private fun focusFirst() = appsView.post { appsView.getChildAt(0)?.requestFocus() }

    private fun render() = HomeViews.bindAll(root, System.currentTimeMillis(), weather, sport, photo?.caption)

    private fun showPhoto() {
        val p = photo ?: return
        lifecycleScope.launch {
            val bmp = withContext(Dispatchers.IO) { PhotoApi.decode(p) } ?: return@launch
            photoView.alpha = 0f
            photoView.setImageBitmap(bmp)
            photoView.animate().alpha(1f).setDuration(600).start()
        }
    }

    private fun refreshApps() {
        lifecycleScope.launch {
            allApps = withContext(Dispatchers.IO) { store.installed() }
            setApps(store.homeApps(allApps) + AppStore.specialTiles())
        }
    }

    /** Toutes les tuiles tiennent sur la largeur de l'écran (140 dp au plus chacune). */
    private fun setApps(list: List<AppEntry>) {
        val d = resources.displayMetrics.density
        val avail = resources.displayMetrics.widthPixels - appsView.paddingStart - appsView.paddingEnd
        val perTile = avail / list.size.coerceAtLeast(1) - (10 * d).toInt()
        appAdapter.tileWidthPx = perTile.coerceIn((96 * d).toInt(), (140 * d).toInt())
        appAdapter.items = list
    }

    private suspend fun refreshOnline() {
        val now = System.currentTimeMillis()
        fun stale(key: String, maxAge: Long) = now - cache.getLong(key, 0) > maxAge

        if (stale("photoAt", 30 * 60_000L)) {
            withContext(Dispatchers.IO) { runCatching { PhotoApi.refresh(this@HomeActivity) }.getOrNull() }
                ?.let { photo = it; showPhoto() }
            cache.edit().putLong("photoAt", now).apply()
        }
        if (stale("weatherAt", 15 * 60_000L)) fetch { httpGet(WeatherApi.URL) }?.let { json ->
            runCatching { WeatherApi.parse(json) }.getOrNull()?.let {
                weather = it
                cache.edit().putString("weather", json).putLong("weatherAt", now).apply()
            }
        }
        val live = sport.any { it.state == MatchState.LIVE }
        if (stale("sportAt", if (live) 60_000L else 15 * 60_000L)) {
            withContext(Dispatchers.IO) { loadSport() }?.let { cards ->
                sport = cards
                cache.edit().putString("sport", encodeSport(cards)).putLong("sportAt", now).apply()
            }
        }
    }

    private suspend fun fetch(block: () -> String): String? =
        withContext(Dispatchers.IO) { runCatching(block).getOrNull() }

    /** Matchs du Barça + galas UFC. null si tout a échoué. */
    private suspend fun loadSport(): List<SportCard>? = withContext(Dispatchers.IO) {
        val teamJobs = SportApi.TEAMS.map { t ->
            async {
                val parts = SportApi.scheduleUrls(t).mapNotNull { u ->
                    runCatching { SportApi.parseSchedule(httpGet(u)) }.getOrNull()
                }
                if (parts.isEmpty()) null else SportApi.pickForTeam(parts.flatten())
            }
        }
        val ufcJob = async { runCatching { SportApi.parseUfc(httpGet(SportApi.UFC_URL)) }.getOrNull() }
        val results = teamJobs.awaitAll() + listOf(ufcJob.await())
        if (results.all { it == null }) null else results.filterNotNull().flatten().distinctBy { it.id }
    }

    private fun open(app: AppEntry) {
        if (app.special != null) openSpecial(app.special) else openApp(app.pkg)
    }

    private fun openApp(pkg: String): Boolean {
        val i = store.launchIntent(pkg) ?: return false
        return runCatching { startActivity(i) }.isSuccess
    }

    private fun showAppMenu(app: AppEntry, position: Int) {
        if (app.special != null) return
        val options = arrayOf("Déplacer à gauche", "Déplacer à droite", "Retirer de l'accueil")
        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle(app.label)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> store.move(app.pkg, -1, allApps)
                    1 -> store.move(app.pkg, +1, allApps)
                    2 -> store.toggle(app.pkg, allApps)
                }
                setApps(store.homeApps(allApps) + AppStore.specialTiles())
                val target = when (which) { 0 -> position - 1; 1 -> position + 1; else -> position }
                    .coerceIn(0, appAdapter.itemCount - 1)
                appsView.post { appsView.findViewHolderForAdapterPosition(target)?.itemView?.requestFocus() }
            }
            .show()
    }

    // Cache simple des matchs (une ligne par match, champs séparés par \u001F).
    private fun encodeSport(cards: List<SportCard>) = cards.joinToString("\n") {
        listOf(it.id, it.competition, it.line1, it.line2, it.score1, it.score2, it.time.toString(), it.state.name, it.detail)
            .joinToString("\u001F")
    }

    private fun decodeSport(s: String): List<SportCard> = s.lines().filter { it.isNotBlank() }.map {
        val f = it.split('\u001F')
        SportCard(f[0], f[1], f[2], f[3], f[4], f[5], f[6].toLong(), MatchState.valueOf(f[7]), f.getOrElse(8) { "" })
    }
}
