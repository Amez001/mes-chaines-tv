package com.meschaines.tv

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import coil.load

class CategoryAdapter(
    private val items: List<Category>,
    private val onFocus: (Int) -> Unit,
    private val onClick: (Int) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    /** Lignes affichées : un en-tête de section (String) ou l'index d'une catégorie (Int). */
    private val rows: List<Any> = buildList {
        items.forEachIndexed { i, c ->
            c.section?.let { add(it) }
            add(i)
        }
    }

    fun rowOf(categoryIndex: Int) = rows.indexOf(categoryIndex)

    var selected = -1
        set(value) {
            val old = field; field = value
            if (old >= 0) notifyItemChanged(rowOf(old))
            if (value >= 0) notifyItemChanged(rowOf(value))
        }

    class CatVH(v: View) : RecyclerView.ViewHolder(v) {
        val icon: TextView = v.findViewById(R.id.icon)
        val name: TextView = v.findViewById(R.id.name)
        val bar: View = v.findViewById(R.id.bar)
    }

    class HeaderVH(v: View) : RecyclerView.ViewHolder(v) {
        val title: TextView = v.findViewById(R.id.section)
    }

    override fun getItemViewType(position: Int) = if (rows[position] is String) 0 else 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inf = LayoutInflater.from(parent.context)
        return if (viewType == 0) HeaderVH(inf.inflate(R.layout.item_section, parent, false))
        else CatVH(inf.inflate(R.layout.item_category, parent, false))
    }

    override fun getItemCount() = rows.size

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val row = rows[position]
        if (holder is HeaderVH) {
            holder.title.text = (row as String).uppercase()
            return
        }
        val h = holder as CatVH
        val index = row as Int
        val c = items[index]
        h.icon.text = c.icon
        h.name.text = c.label
        val isSel = index == selected
        h.itemView.isSelected = isSel
        h.bar.visibility = if (isSel) View.VISIBLE else View.INVISIBLE
        h.itemView.setOnFocusChangeListener { _, has -> if (has) onFocus(index) }
        h.itemView.setOnClickListener { onClick(index) }
    }
}

private const val PAYLOAD_FAV = "fav"

class ChannelAdapter(
    private val onClick: (Int) -> Unit,
    private val onLongClick: (Int) -> Unit,
    private val isFav: (Channel) -> Boolean,
    private val logoOverride: ((ImageView, Channel, Int) -> Unit)? = null,
) : RecyclerView.Adapter<ChannelAdapter.VH>() {

    var items: List<Channel> = emptyList()
        private set

    /** Mise à jour avec DiffUtil : les cartes restantes gardent le focus. */
    fun submit(list: List<Channel>) {
        val old = items
        items = list
        DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = old.size
            override fun getNewListSize() = list.size
            override fun areItemsTheSame(o: Int, n: Int) = old[o].url == list[n].url
            override fun areContentsTheSame(o: Int, n: Int) = old[o] == list[n]
        }).dispatchUpdatesTo(this)
    }

    /** Met à jour seulement les étoiles, sans recréer les cartes. */
    fun refreshFavMarks() = notifyItemRangeChanged(0, items.size, PAYLOAD_FAV)

    fun indexOfUrl(url: String?) = items.indexOfFirst { it.url == url }

    override fun onBindViewHolder(h: VH, position: Int, payloads: MutableList<Any>) {
        if (payloads.contains(PAYLOAD_FAV)) {
            h.fav.visibility = if (isFav(items[position])) View.VISIBLE else View.GONE
        } else {
            onBindViewHolder(h, position)
        }
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val logo: ImageView = v.findViewById(R.id.logo)
        val name: TextView = v.findViewById(R.id.name)
        val sub: TextView = v.findViewById(R.id.sub)
        val fav: TextView = v.findViewById(R.id.fav)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_channel, parent, false)
        v.setOnFocusChangeListener { view, has ->
            val s = if (has) 1.07f else 1f
            view.animate().scaleX(s).scaleY(s).setDuration(120).start()
            view.elevation = if (has) 12f else 0f
        }
        return VH(v)
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val c = items[position]
        h.name.text = c.name
        h.sub.text = c.subtitle
        h.fav.visibility = if (isFav(c)) View.VISIBLE else View.GONE
        if (logoOverride != null) {
            logoOverride.invoke(h.logo, c, position)
        } else if (c.logo != null) {
            h.logo.load(c.logo) {
                crossfade(true)
                placeholder(R.drawable.ic_tv)
                error(R.drawable.ic_tv)
            }
        } else {
            h.logo.setImageResource(R.drawable.ic_tv)
        }
        h.itemView.setOnClickListener { onClick(h.bindingAdapterPosition) }
        h.itemView.setOnLongClickListener { onLongClick(h.bindingAdapterPosition); true }
    }
}
