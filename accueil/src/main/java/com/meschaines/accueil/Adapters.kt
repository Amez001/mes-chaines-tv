package com.meschaines.accueil

import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView

/** Agrandit doucement la tuile qui a le focus. */
fun View.focusZoom(scale: Float = 1.08f) {
    setOnFocusChangeListener { v, has ->
        v.animate().scaleX(if (has) scale else 1f).scaleY(if (has) scale else 1f)
            .translationZ(if (has) 8f else 0f).setDuration(140).start()
    }
}

class AppAdapter(
    private val onOpen: (AppEntry) -> Unit,
    private val onMenu: (AppEntry, Int) -> Unit,
    private val showHiddenBadge: Boolean = false,
) : RecyclerView.Adapter<AppAdapter.VH>() {

    var items: List<AppEntry> = emptyList()
        set(v) { field = v; notifyDataSetChanged() }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val banner: ImageView = v.findViewById(R.id.banner)
        val iconBox: View = v.findViewById(R.id.iconBox)
        val icon: ImageView = v.findViewById(R.id.icon)
        val glyph: TextView = v.findViewById(R.id.glyph)
        val label: TextView = v.findViewById(R.id.label)
        val badge: TextView = v.findViewById(R.id.badge)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
        v.focusZoom()
        return VH(v)
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val app = items[position]
        h.itemView.contentDescription = app.label
        if (app.banner != null && app.special == null) {
            h.banner.visibility = View.VISIBLE
            h.iconBox.visibility = View.GONE
            h.banner.setImageDrawable(app.banner)
        } else {
            h.banner.visibility = View.GONE
            h.iconBox.visibility = View.VISIBLE
            h.label.text = app.label
            if (app.special != null) {
                h.icon.visibility = View.GONE
                h.glyph.visibility = View.VISIBLE
                h.glyph.text = app.special.glyph
                h.glyph.setTextColor(ContextCompat.getColor(h.itemView.context, R.color.accent))
            } else {
                h.glyph.visibility = View.GONE
                h.icon.visibility = View.VISIBLE
                h.icon.setImageDrawable(app.icon)
            }
        }
        h.itemView.alpha = if (showHiddenBadge && !app.visible) 0.55f else 1f
        h.badge.visibility = if (showHiddenBadge && !app.visible && app.special == null) View.VISIBLE else View.GONE
        h.itemView.setOnClickListener { onOpen(app) }
        h.itemView.setOnLongClickListener { onMenu(app, h.bindingAdapterPosition); true }
        h.itemView.setOnKeyListener { _, code, ev ->
            if (code == KeyEvent.KEYCODE_MENU && ev.action == KeyEvent.ACTION_UP) {
                onMenu(app, h.bindingAdapterPosition); true
            } else false
        }
    }
}

class SportAdapter(private val onOpen: (SportCard) -> Unit) : RecyclerView.Adapter<SportAdapter.VH>() {

    var items: List<SportCard> = emptyList()
        set(v) { field = v; notifyDataSetChanged() }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val competition: TextView = v.findViewById(R.id.competition)
        val whenView: TextView = v.findViewById(R.id.`when`)
        val line1: TextView = v.findViewById(R.id.line1)
        val line2: TextView = v.findViewById(R.id.line2)
        val score1: TextView = v.findViewById(R.id.score1)
        val score2: TextView = v.findViewById(R.id.score2)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_sport, parent, false)
        v.focusZoom(1.05f)
        return VH(v)
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val c = items[position]
        val ctx = h.itemView.context
        h.competition.text = c.competition
        h.whenView.text = SportApi.whenLabel(c)
        val live = c.state == MatchState.LIVE
        h.whenView.setBackgroundResource(if (live) R.drawable.live_bg else 0)
        h.whenView.setTextColor(ContextCompat.getColor(ctx, when {
            live -> R.color.text
            c.state == MatchState.POST -> R.color.text_dim
            else -> R.color.accent
        }))
        h.line1.text = c.line1
        h.line2.text = c.line2
        h.score1.text = c.score1
        h.score2.text = c.score2
        // Le gagnant en blanc, le perdant grisé.
        val s1 = c.score1.toIntOrNull()
        val s2 = c.score2.toIntOrNull()
        val dim = ContextCompat.getColor(ctx, R.color.text_soft)
        val bright = ContextCompat.getColor(ctx, R.color.text)
        val lose1 = c.state == MatchState.POST && s1 != null && s2 != null && s1 < s2
        val lose2 = c.state == MatchState.POST && s1 != null && s2 != null && s2 < s1
        h.line1.setTextColor(if (lose1) dim else bright); h.score1.setTextColor(if (lose1) dim else bright)
        h.line2.setTextColor(if (lose2) dim else bright); h.score2.setTextColor(if (lose2) dim else bright)
        if (c.competition.startsWith("MMA")) {
            h.line1.textSize = 14f
            h.line1.setTextColor(dim)
        } else h.line1.textSize = 17f
        h.itemView.setOnClickListener { onOpen(c) }
    }
}
