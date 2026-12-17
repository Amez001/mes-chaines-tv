package com.meschaines.tv

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil.load

@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var buffering: ProgressBar
    private lateinit var error: TextView
    private lateinit var overlay: View
    private lateinit var ovLogo: ImageView
    private lateinit var ovName: TextView
    private lateinit var ovInfo: TextView

    private val handler = Handler(Looper.getMainLooper())
    private val hideOverlay = Runnable { overlay.animate().alpha(0f).setDuration(300).start() }
    private var retried = false

    private val channels get() = PlayerQueue.channels
    private var index: Int
        get() = PlayerQueue.index
        set(v) { PlayerQueue.index = v }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_player)
        playerView = findViewById(R.id.playerView)
        buffering = findViewById(R.id.buffering)
        error = findViewById(R.id.error)
        overlay = findViewById(R.id.overlay)
        ovLogo = findViewById(R.id.ovLogo)
        ovName = findViewById(R.id.ovName)
        ovInfo = findViewById(R.id.ovInfo)
        if (channels.isEmpty()) finish()
    }

    override fun onStart() {
        super.onStart()
        if (channels.isEmpty()) return
        player = ExoPlayer.Builder(this).build().also { p ->
            playerView.player = p
            p.addListener(listener)
        }
        playChannel()
    }

    override fun onStop() {
        super.onStop()
        handler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            buffering.visibility = if (state == Player.STATE_BUFFERING) View.VISIBLE else View.GONE
            if (state == Player.STATE_READY) {
                channels.getOrNull(index)?.let { Health.mark(applicationContext, it.url, true) }
                error.visibility = View.GONE
                retried = false
            }
        }

        override fun onPlayerError(e: PlaybackException) {
            val p = player ?: return
            if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW || !retried) {
                retried = true
                p.seekToDefaultPosition()
                p.prepare()
                return
            }
            buffering.visibility = View.GONE
            channels.getOrNull(index)?.let { Health.mark(applicationContext, it.url, false) }
            error.text = "Cette chaîne est indisponible pour le moment.\n▲ ▼ pour changer de chaîne, Retour pour revenir à la liste."
            error.visibility = View.VISIBLE
            showOverlay()
        }
    }

    private fun playChannel() {
        val p = player ?: return
        val ch = channels.getOrNull(index) ?: return
        getSharedPreferences("ui", MODE_PRIVATE).edit().putString("last_url", ch.url).apply()
        retried = false
        error.visibility = View.GONE
        buffering.visibility = View.VISIBLE

        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(ch.userAgent ?: Repository.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)
        ch.referrer?.let { http.setDefaultRequestProperties(mapOf("Referer" to it)) }

        val item = MediaItem.Builder().setUri(Uri.parse(ch.url)).apply {
            val u = ch.url.lowercase()
            when {
                ".m3u8" in u -> setMimeType(MimeTypes.APPLICATION_M3U8)
                ".mpd" in u -> setMimeType(MimeTypes.APPLICATION_MPD)
            }
        }.build()

        val source = DefaultMediaSourceFactory(this).setDataSourceFactory(http).createMediaSource(item)
        p.setMediaSource(source)
        p.prepare()
        p.playWhenReady = true
        showOverlay()
    }

    private fun showOverlay() {
        val ch = channels.getOrNull(index) ?: return
        ovName.text = ch.name
        val fav = if (Favorites.isFavorite(this, ch.url)) "★ Favori" else null
        ovInfo.text = listOfNotNull(
            "${index + 1} / ${channels.size}",
            ch.subtitle.ifBlank { null },
            fav,
        ).joinToString("   ·   ")
        if (ch.logo != null) ovLogo.load(ch.logo) { error(R.drawable.ic_tv) } else ovLogo.setImageResource(R.drawable.ic_tv)
        overlay.animate().cancel()
        overlay.alpha = 1f
        handler.removeCallbacks(hideOverlay)
        handler.postDelayed(hideOverlay, 4500)
    }

    private fun zap(delta: Int) {
        if (channels.isEmpty()) return
        index = (index + delta + channels.size) % channels.size
        playChannel()
    }

    private fun toggleFav() {
        val ch = channels.getOrNull(index) ?: return
        val added = Favorites.toggle(this, ch)
        Toast.makeText(this, if (added) "★ Ajoutée aux favoris" else "Retirée des favoris", Toast.LENGTH_SHORT).show()
        showOverlay()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> { zap(-1); return true }
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> { zap(1); return true }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                event.startTracking()
                return true
            }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_INFO -> { showOverlay(); return true }
            KeyEvent.KEYCODE_MENU -> { toggleFav(); return true }
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                player?.let { it.playWhenReady = !it.playWhenReady }
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyLongPress(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            toggleFav(); return true
        }
        return super.onKeyLongPress(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)) {
            if (!event.isCanceled && event.flags and KeyEvent.FLAG_CANCELED_LONG_PRESS == 0) {
                if (error.visibility == View.VISIBLE) playChannel() else showOverlay()
            }
            return true
        }
        return super.onKeyUp(keyCode, event)
    }
}
