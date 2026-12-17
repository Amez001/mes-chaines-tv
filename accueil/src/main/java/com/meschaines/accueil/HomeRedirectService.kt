package com.meschaines.accueil

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent

/**
 * Fire OS ne laisse pas choisir un autre écran d'accueil. Ce service voit quand le menu
 * Amazon passe au premier plan (bouton Accueil, démarrage de la télé…) et ouvre aussitôt
 * Mon Accueil par-dessus.
 */
class HomeRedirectService : AccessibilityService() {

    private var lastRedirect = 0L
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    /**
     * Au démarrage de la télé (ou après une mise à jour), le menu Amazon est souvent déjà affiché :
     * aucun événement n'arrive. On regarde donc ce qui est à l'écran quelques fois juste après le démarrage.
     */
    override fun onServiceConnected() {
        super.onServiceConnected()
        for (delay in longArrayOf(500, 3_000, 8_000, 15_000)) handler.postDelayed(::checkForeground, delay)
    }

    private fun checkForeground() {
        val pkg = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull() ?: return
        if (pkg in AppStore.AMAZON_LAUNCHERS) {
            Log.i(TAG, "Menu Amazon déjà affiché au démarrage du service")
            redirect()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString().orEmpty()

        if (pkg in AppStore.AMAZON_LAUNCHERS) {
            Log.i(TAG, "Amazon : $pkg/$cls")
            redirect()
        } else if (pkg != packageName && pkg !in SYSTEM_OVERLAYS) {
            // Tu as ouvert une vraie app : le bouton Accueil ramène de nouveau ici.
            pausedUntil = 0L
        }
    }

    private fun redirect() {
        if (isPaused()) return
        val now = SystemClock.uptimeMillis()
        if (now - lastRedirect < 1200) return
        lastRedirect = now
        // CLEAR_TOP : on revient toujours sur l'accueil lui-même, jamais sur « Toutes les apps ».
        val intent = Intent(this, HomeActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION
        )
        runCatching { startActivity(intent) }.onFailure { Log.w(TAG, "redirection impossible", it) }
    }

    override fun onInterrupt() {}

    companion object {
        private const val TAG = "MonAccueil"
        private val SYSTEM_OVERLAYS = setOf("android", "com.android.systemui", "com.amazon.tv.notificationcenter")

        @Volatile private var pausedUntil = 0L

        /** « Menu Amazon » : on laisse faire jusqu'à la prochaine app ouverte (30 min max). */
        fun pauseForAmazon() {
            pausedUntil = SystemClock.uptimeMillis() + 30 * 60_000L
        }

        private fun isPaused() = SystemClock.uptimeMillis() < pausedUntil

        fun isEnabled(context: Context): Boolean {
            val me = ComponentName(context, HomeRedirectService::class.java).flattenToString()
            val list = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?: return false
            return list.split(':').any { it.equals(me, true) || it.equals(ComponentName(context, HomeRedirectService::class.java).flattenToShortString(), true) }
        }
    }
}
