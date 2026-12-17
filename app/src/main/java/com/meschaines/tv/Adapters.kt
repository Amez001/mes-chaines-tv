package com.meschaines.tv

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load

class CategoryAdapter(
    private val items: List<Category>,
    private val onFocus: (Int) -> Unit,
    private val onClick: (Int) -> Unit,
) : RecyclerView.Adapter<CategoryAdapter.VH>() {

    var selected = -1
        set(value) {
            val old = field; field = value
            if (old >= 0) notifyItemChanged(old)
            if (value >= 0) notifyItemChanged(value)
        }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val icon: TextView = v.findViewById(R.id.icon)
        val name: TextView = v.findViewById(R.id.name)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_category, parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val c = items[position]
        h.icon.text = c.icon
        h.name.text = c.label
        h.itemView.isSelected = position == selected
        h.itemView.setOnFocusChangeListener { v, has ->
            h.name.setTextColor(if (has) 0xFF111111.toInt() else v.context.getColor(R.color.text))
            if (has) onFocus(h.bindingAdapterPosition)
        }
        h.itemView.setOnClickListener { onClick(h.bindingAdapterPosition) }
    }
}

class ChannelAdapter(
    private val onClick: (Int) -> Unit,
    private val onLongClick: (Int) -> Unit,
    private val isFav: (Channel) -> Boolean,
) : RecyclerView.Adapter<ChannelAdapter.VH>() {

    var items: List<Channel> = emptyList()
        private set

    fun submit(list: List<Channel>) {
        items = list
        notifyDataSetChanged()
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
        if (c.logo != null) {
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
