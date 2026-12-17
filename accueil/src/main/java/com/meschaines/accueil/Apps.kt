package com.meschaines.accueil

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable

/** Une tuile de la rangée « Mes apps ». */
data class AppEntry(
    val pkg: String,
    val label: String,
    val banner: Drawable? = null,
    val icon: Drawable? = null,
    val special: Special? = null,
    val visible: Boolean = true,
)

enum class Special(val label: String, val icon: Int) {
    ALL_APPS("Toutes les apps", R.drawable.ic_all_apps),
    SETTINGS("Paramètres", R.drawable.ic_settings),
    AMAZON("Menu Amazon", R.drawable.ic_amazon_home),
}

/** Apps installées, ordre et choix de ce qui s'affiche sur l'accueil. */
class AppStore(private val context: Context) {

    private val pm: PackageManager = context.packageManager
    private val prefs = context.getSharedPreferences("apps", Context.MODE_PRIVATE)

    /**
     * Les apps télé qu'on peut ouvrir. Les apps « téléphone » (sans écran télé) ne sont gardées
     * que si elles ne viennent pas d'Amazon ou d'Android : ça écarte les outils système.
     */
    fun installed(): List<AppEntry> {
        val found = LinkedHashMap<String, AppEntry>()
        for (cat in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(cat)
            for (ri in pm.queryIntentActivities(intent, 0)) {
                val pkg = ri.activityInfo.packageName
                if (pkg in found || isExcluded(pkg)) continue
                if (cat == Intent.CATEGORY_LAUNCHER && isSystemVendor(pkg)) continue
                val banner = runCatching { ri.activityInfo.loadBanner(pm) }.getOrNull()
                    ?: runCatching { ri.activityInfo.applicationInfo.loadBanner(pm) }.getOrNull()
                found[pkg] = AppEntry(
                    pkg = pkg,
                    label = ri.loadLabel(pm).toString(),
                    banner = banner,
                    icon = runCatching { ri.loadIcon(pm) }.getOrNull(),
                )
            }
        }
        return found.values.toList()
    }

    private fun isExcluded(pkg: String) =
        pkg == context.packageName || pkg in AMAZON_LAUNCHERS || pkg in AMAZON_TOOLS || pkg.startsWith("com.amazon.tv.settings")

    private fun isSystemVendor(pkg: String) =
        pkg.startsWith("com.amazon.") || pkg.startsWith("com.android.") || pkg.startsWith("android") || pkg.startsWith("com.google.android.")

    /** Apps affichées sur l'accueil, dans l'ordre choisi. */
    fun homeApps(all: List<AppEntry> = installed()): List<AppEntry> {
        val shown = shownPackages(all)
        val byPkg = all.associateBy { it.pkg }
        return shown.mapNotNull { byPkg[it] }
    }

    /** Liste ordonnée des paquets visibles. Au premier lancement : seulement tes apps à toi. */
    fun shownPackages(all: List<AppEntry>): List<String> {
        val saved = prefs.getString(KEY_SHOWN, null)
        if (saved != null) {
            val installed = all.map { it.pkg }.toSet()
            return saved.split(',').filter { it.isNotBlank() && it in installed }
        }
        return defaultSelection(all.map { it.pkg to it.label })
    }

    fun save(pkgs: List<String>) {
        prefs.edit().putString(KEY_SHOWN, pkgs.joinToString(",")).apply()
    }

    fun toggle(pkg: String, all: List<AppEntry>) {
        val cur = shownPackages(all).toMutableList()
        if (!cur.remove(pkg)) cur.add(pkg)
        save(cur)
    }

    fun move(pkg: String, delta: Int, all: List<AppEntry>) {
        val cur = shownPackages(all).toMutableList()
        val i = cur.indexOf(pkg)
        val j = i + delta
        if (i < 0 || j < 0 || j >= cur.size) return
        cur.removeAt(i)
        cur.add(j, pkg)
        save(cur)
    }

    fun launchIntent(pkg: String): Intent? =
        (pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg))
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    companion object {
        private const val KEY_SHOWN = "shown"

        val AMAZON_LAUNCHERS = setOf("com.amazon.tv.launcher", "com.amazon.firehomestarter")

        /** Outils Amazon qui ont une tuile télé mais ne servent à rien ici. */
        val AMAZON_TOOLS = setOf(
            "com.amazon.firetv.troubleshooting", "com.amazon.smarthomemapviewapp",
            "com.amazon.spiderpork", "com.amazon.whasettings",
        )

        const val TABLEAU = "com.meschaines.tableau"

        /** Tes apps : Mes Chaînes TV, Mon Tableau, Netflix, YouTube, Prime Video, TSN (dans cet ordre). */
        private val FAVORITES: List<(String, String) -> Boolean> = listOf(
            { p, _ -> p == "com.meschaines.tv" },
            { p, _ -> p == TABLEAU },
            { p, l -> p == "com.netflix.ninja" || l.equals("Netflix", true) },
            { p, l -> p == "com.amazon.firetv.youtube" || p == "com.google.android.youtube.tv" || l.equals("YouTube", true) },
            { p, l -> p == "com.amazon.firebat" || p == "com.amazon.avod" || p == "com.amazon.avod.thirdpartyclient" || l.contains("Prime Video", true) },
            { p, _ -> p == "ca.tsn.mobile.android" },
        )

        fun defaultSelection(apps: List<Pair<String, String>>): List<String> {
            val out = ArrayList<String>()
            for (match in FAVORITES) {
                apps.firstOrNull { (p, l) -> match(p, l) && p !in out }?.let { out.add(it.first) }
            }
            return out
        }

        /** Au bout de la rangée de l'accueil : une seule tuile, « Toutes les apps ». */
        fun specialTiles() = listOf(special(Special.ALL_APPS))

        fun special(s: Special) = AppEntry(pkg = "special:" + s.name, label = s.label, special = s)
    }
}

fun Context.openSpecial(s: Special) {
    val intent = when (s) {
        Special.ALL_APPS -> Intent(this, AllAppsActivity::class.java)
        Special.SETTINGS -> Intent(android.provider.Settings.ACTION_SETTINGS)
        Special.AMAZON -> {
            // On laisse le menu Amazon s'afficher jusqu'à ce que tu ouvres une autre app.
            HomeRedirectService.pauseForAmazon()
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage("com.amazon.tv.launcher")
        }
    }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { startActivity(intent) }
}

