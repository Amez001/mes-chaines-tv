package com.meschaines.accueil

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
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
    private lateinit var appsView: RecyclerView
    private lateinit var appAdapter: AppAdapter
    private lateinit var sportAdapter: SportAdapter
    private lateinit var sportStatus: TextView
    private lateinit var hint: TextView

    private var allApps: List<AppEntry> = emptyList()
    private var weather: Weather? = null
    private var prayers: PrayerDay? = null
    private var tick: Job? = null

    private val cache by lazy { getSharedPreferences("cache", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)
        root = findViewById(android.R.id.content)
        store = AppStore(this)

        // Retour sur l'accueil : on reste ici.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { appsView.getChildAt(0)?.requestFocus() }
        })

        hint = findViewById(R.id.hint)
        sportStatus = findViewById(R.id.sportStatus)
        appsView = findViewById(R.id.apps)
        appsView.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        appAdapter = AppAdapter(onOpen = ::open, onMenu = ::showAppMenu)
        appsView.adapter = appAdapter
        appsView.itemAnimator = null

        val sportView = findViewById<RecyclerView>(R.id.sport)
        sportView.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        sportAdapter = SportAdapter { openApp("com.meschaines.tv") }
        sportView.adapter = sportAdapter
        sportView.itemAnimator = null

        // Affichage immédiat depuis le cache, puis mise à jour en ligne.
        weather = cache.getString("weather", null)?.let { runCatching { WeatherApi.parse(it) }.getOrNull() }
        prayers = cache.getString("prayers", null)?.let { j ->
            val key = cache.getString("prayersKey", "").orEmpty()
            runCatching { PrayerApi.parse(j, key) }.getOrNull()?.takeIf { it.dateKey == PrayerApi.dateKey() }
        }
        cache.getString("sport", null)?.let { runCatching { sportAdapter.items = decodeSport(it) } }
        renderHeader()
    }

    override fun onResume() {
        super.onResume()
        refreshApps()
        hint.visibility = if (HomeRedirectService.isEnabled(this)) View.GONE else View.VISIBLE
        hint.text = "Le bouton Accueil ouvre encore le menu Amazon : active « Mon Accueil » dans Paramètres > Accessibilité."
        tick?.cancel()
        tick = lifecycleScope.launch {
            refreshOnline()
            while (isActive) {
                renderHeader()
                delay(30_000)
                if (prayers?.dateKey != PrayerApi.dateKey()) refreshOnline(force = true)
            }
        }
        if (appsView.findFocus() == null) appsView.post { appsView.getChildAt(0)?.requestFocus() }
    }

    override fun onPause() {
        super.onPause()
        tick?.cancel()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Bouton Accueil : retour sur la première tuile.
        appsView.scrollToPosition(0)
        appsView.post { appsView.getChildAt(0)?.requestFocus() }
    }

    private fun renderHeader() {
        val now = System.currentTimeMillis()
        HomeViews.bindDate(root, now, prayers?.hijri)
        HomeViews.bindWeather(root, weather)
        HomeViews.bindPrayers(root, prayers, minutesNowToronto(now))
    }

    private fun refreshApps() {
        lifecycleScope.launch {
            allApps = withContext(Dispatchers.IO) { store.installed() }
            appAdapter.items = store.homeApps(allApps) + AppStore.specialTiles()
        }
    }

    private suspend fun refreshOnline(force: Boolean = false) {
        val now = System.currentTimeMillis()
        fun stale(key: String, maxAge: Long) = force || now - cache.getLong(key, 0) > maxAge

        if (stale("weatherAt", 15 * 60_000L)) fetch { httpGet(WeatherApi.URL) }?.let { json ->
            runCatching { WeatherApi.parse(json) }.getOrNull()?.let {
                weather = it
                cache.edit().putString("weather", json).putLong("weatherAt", now).apply()
            }
        }
        val key = PrayerApi.dateKey(now)
        if (prayers?.dateKey != key) fetch { httpGet(PrayerApi.url(key)) }?.let { json ->
            runCatching { PrayerApi.parse(json, key) }.getOrNull()?.let {
                prayers = it
                cache.edit().putString("prayers", json).putString("prayersKey", key).apply()
            }
        }
        renderHeader()

        if (stale("sportAt", 10 * 60_000L)) {
            if (sportAdapter.items.isEmpty()) sportStatus.text = "Chargement…"
            val cards = withContext(Dispatchers.IO) { loadSport() }
            if (cards != null) {
                sportAdapter.items = cards
                cache.edit().putString("sport", encodeSport(cards)).putLong("sportAt", now).apply()
            }
            sportStatus.text = when {
                sportAdapter.items.isNotEmpty() -> ""
                cards == null -> "Pas de connexion"
                else -> "Aucun match prévu"
            }
        }
    }

    private suspend fun fetch(block: () -> String): String? =
        withContext(Dispatchers.IO) { runCatching(block).getOrNull() }

    /** Matchs de tes équipes + prochain gala UFC. null si tout a échoué. */
    private suspend fun loadSport(): List<SportCard>? = withContext(Dispatchers.IO) {
        val teamJobs = SportApi.TEAMS.map { t ->
            async {
                val parts = SportApi.scheduleUrls(t).mapNotNull { u ->
                    runCatching { SportApi.parseSchedule(httpGet(u)) }.getOrNull()
                }
                if (parts.isEmpty()) null else SportApi.pickForTeam(parts.flatten())
            }
        }
        val ufcJob = async {
            runCatching { SportApi.parseUfc(httpGet(SportApi.UFC_URL)) }.getOrNull()
                ?.filter { it.state != MatchState.POST }?.sortedBy { it.time }?.take(1)
        }
        val results = teamJobs.awaitAll() + listOf(ufcJob.await())
        if (results.all { it == null }) return@withContext null
        val all = results.filterNotNull().flatten().distinctBy { it.id }
        val live = all.filter { it.state == MatchState.LIVE }
        val upcoming = all.filter { it.state == MatchState.PRE }.sortedBy { it.time }
        val past = all.filter { it.state == MatchState.POST }.sortedByDescending { it.time }
        live + upcoming + past
    }

    private fun open(app: AppEntry) {
        if (app.special != null) openSpecial(app.special) else openApp(app.pkg)
    }

    private fun openApp(pkg: String) {
        val i = store.launchIntent(pkg) ?: return
        runCatching { startActivity(i) }
    }

    private fun showAppMenu(app: AppEntry, position: Int) {
        if (app.special != null) return
        val options = arrayOf("◀  Déplacer à gauche", "Déplacer à droite  ▶", "Retirer de l'accueil")
        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle(app.label)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> store.move(app.pkg, -1, allApps)
                    1 -> store.move(app.pkg, +1, allApps)
                    2 -> store.toggle(app.pkg, allApps)
                }
                appAdapter.items = store.homeApps(allApps) + AppStore.specialTiles()
                val target = when (which) { 0 -> position - 1; 1 -> position + 1; else -> position }
                    .coerceIn(0, appAdapter.itemCount - 1)
                appsView.post { appsView.findViewHolderForAdapterPosition(target)?.itemView?.requestFocus() }
            }
            .show()
    }

    // Cache simple des cartes sport (une ligne par carte, champs séparés par \u001F).
    private fun encodeSport(cards: List<SportCard>) = cards.joinToString("\n") {
        listOf(it.id, it.competition, it.line1, it.line2, it.score1, it.score2, it.time.toString(), it.state.name, it.detail)
            .joinToString("\u001F")
    }

    private fun decodeSport(s: String): List<SportCard> = s.lines().filter { it.isNotBlank() }.map {
        val f = it.split('\u001F')
        SportCard(f[0], f[1], f[2], f[3], f[4], f[5], f[6].toLong(), MatchState.valueOf(f[7]), f.getOrElse(8) { "" })
    }
}
