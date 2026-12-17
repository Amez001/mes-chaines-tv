package com.meschaines.accueil

import android.graphics.Outline
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class AppAdapter(
    private val onOpen: (AppEntry) -> Unit,
    private val onMenu: (AppEntry, Int) -> Unit,
    /** Écran « Toutes les apps » : noms toujours visibles, apps hors accueil estompées. */
    private val gridMode: Boolean = false,
) : RecyclerView.Adapter<AppAdapter.VH>() {

    var items: List<AppEntry> = emptyList()
        set(v) { field = v; notifyDataSetChanged() }

    /** Largeur des tuiles en px (0 = taille du layout). L'accueil la règle pour que toutes les apps tiennent. */
    var tileWidthPx = 0
        set(v) { if (field != v) { field = v; notifyDataSetChanged() } }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tile: View = v.findViewById(R.id.tile)
        val banner: ImageView = v.findViewById(R.id.banner)
        val iconBox: View = v.findViewById(R.id.iconBox)
        val icon: ImageView = v.findViewById(R.id.icon)
        val iconLabel: TextView = v.findViewById(R.id.iconLabel)
        val label: TextView = v.findViewById(R.id.label)
        val onHome: View = v.findViewById(R.id.onHome)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
        val h = VH(v)
        val r = 6 * parent.resources.displayMetrics.density
        h.banner.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, o: Outline) = o.setRoundRect(0, 0, view.width, view.height, r)
        }
        h.banner.clipToOutline = true
        return h
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val app = items[position]
        if (tileWidthPx > 0) {
            h.tile.layoutParams = h.tile.layoutParams.apply { width = tileWidthPx; height = tileWidthPx * 82 / 140 }
            h.label.layoutParams = h.label.layoutParams.apply { width = tileWidthPx }
        }
        h.itemView.contentDescription = app.label
        val useBanner = app.banner != null && app.special == null
        h.banner.visibility = if (useBanner) View.VISIBLE else View.GONE
        h.iconBox.visibility = if (useBanner) View.GONE else View.VISIBLE
        if (useBanner) {
            // Bannière 16:9 : remplit la tuile. Sinon on l'affiche en entier sur fond sombre, sans la rogner.
            val b = app.banner!!
            val ratio = if (b.intrinsicHeight > 0) b.intrinsicWidth.toFloat() / b.intrinsicHeight else 0f
            val wide = ratio in 1.7f..1.85f
            h.banner.scaleType = if (wide) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
            h.banner.setBackgroundColor(if (wide) 0 else 0xFF1B212C.toInt())
            h.banner.setImageDrawable(b)
        }
        else {
            if (app.special != null) h.icon.setImageResource(app.special.icon) else h.icon.setImageDrawable(app.icon)
            h.iconLabel.text = app.label
        }
        h.label.text = app.label
        h.onHome.visibility = if (gridMode && app.visible && app.special == null) View.VISIBLE else View.GONE
        val rest = 0.86f
        if (gridMode) (h.itemView.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin =
            (22 * h.itemView.resources.displayMetrics.density).toInt()
        applyFocus(h, h.itemView.isFocused, rest, animate = false)
        h.itemView.setOnFocusChangeListener { _, has -> applyFocus(h, has, rest, animate = true) }
        h.itemView.setOnClickListener { onOpen(app) }
        h.itemView.setOnLongClickListener { onMenu(app, h.bindingAdapterPosition); true }
        h.itemView.setOnKeyListener { _, code, ev ->
            if (code == KeyEvent.KEYCODE_MENU && ev.action == KeyEvent.ACTION_UP) {
                onMenu(app, h.bindingAdapterPosition); true
            } else false
        }
    }

    private fun applyFocus(h: VH, has: Boolean, rest: Float, animate: Boolean) {
        val s = if (has) 1.1f else 1f
        val a = if (has) 1f else rest
        // Le nom n'apparaît que sous l'app choisie (toujours visible dans la grille).
        h.label.visibility = if (has || gridMode) View.VISIBLE else View.INVISIBLE
        h.label.alpha = if (has) 1f else 0.75f
        if (animate) {
            h.tile.animate().scaleX(s).scaleY(s).alpha(a).setDuration(160).start()
        } else {
            h.tile.scaleX = s; h.tile.scaleY = s; h.tile.alpha = a
        }
    }
}
