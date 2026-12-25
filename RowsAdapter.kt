package com.microtec.tvlauncher.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.microtec.tvlauncher.R
import com.microtec.tvlauncher.data.CategoryEntity
import com.microtec.tvlauncher.data.LauncherSettings
import com.microtec.tvlauncher.util.IconCache

data class LauncherItem(
    val id: String,
    val label: String,
    val packageName: String? = null,
    val inputId: String? = null,
    val inputType: String? = null
)
data class LauncherRow(val category: CategoryEntity, val items: List<LauncherItem>)

/**
 * Projectivy-style rows: one vertical RecyclerView of category rows, each row a
 * horizontal RecyclerView of cards. A shared RecycledViewPool caps view creation
 * on low-end TVs; focus is a subtle 1.07x scale + white border, no blur/glow shaders.
 */
class RowsAdapter(
    private val settings: () -> LauncherSettings,
    private val onItemClick: (LauncherItem) -> Unit,
    private val onItemLongClick: (LauncherRow, LauncherItem) -> Unit
) : RecyclerView.Adapter<RowsAdapter.RowHolder>() {

    private var rows: List<LauncherRow> = emptyList()
    private val pool = RecyclerView.RecycledViewPool().apply { setMaxRecycledViews(0, 24) }

    fun submit(newRows: List<LauncherRow>) { rows = newRows; notifyDataSetChanged() }
    fun clear() { rows = emptyList(); notifyDataSetChanged(); pool.clear() }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_row, parent, false)
        return RowHolder(view)
    }
    override fun getItemCount(): Int = rows.size
    override fun onBindViewHolder(holder: RowHolder, position: Int) = holder.bind(rows[position])
    override fun onViewRecycled(holder: RowHolder) { holder.unbind(); super.onViewRecycled(holder) }

    inner class RowHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val title: TextView = view.findViewById(R.id.rowTitle)
        private val apps: RecyclerView = view.findViewById(R.id.rowApps)
        fun bind(row: LauncherRow) {
            val s = settings()
            title.text = row.category.name
            val density = itemView.resources.displayMetrics.density
            (itemView.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
                it.bottomMargin = (s.rowSpacingDp * density).toInt(); itemView.layoutParams = it
            }
            apps.layoutManager = LinearLayoutManager(itemView.context, LinearLayoutManager.HORIZONTAL, false)
            apps.setRecycledViewPool(pool)
            apps.setHasFixedSize(true)
            apps.itemAnimator = null
            apps.adapter = CardAdapter(row, s, onItemClick, onItemLongClick)
        }
        fun unbind() { apps.adapter = null }
    }

    private class CardAdapter(
        private val row: LauncherRow,
        private val s: LauncherSettings,
        private val onClick: (LauncherItem) -> Unit,
        private val onLongClick: (LauncherRow, LauncherItem) -> Unit
    ) : RecyclerView.Adapter<CardAdapter.CardHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CardHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_card, parent, false)
            return CardHolder(view)
        }
        override fun getItemCount(): Int = row.items.size
        override fun onBindViewHolder(holder: CardHolder, position: Int) = holder.bind(row.items[position])
        override fun onViewRecycled(holder: CardHolder) { holder.unbind(); super.onViewRecycled(holder) }

        inner class CardHolder(view: View) : RecyclerView.ViewHolder(view) {
            private val icon: ImageView = view.findViewById(R.id.cardIcon)
            private val title: TextView = view.findViewById(R.id.cardTitle)
            fun bind(item: LauncherItem) {
                val density = itemView.resources.displayMetrics.density
                val scale = s.effectiveCardScale()
                val width = (176 * scale * density).toInt()
                val height = (104 * scale * density).toInt()
                itemView.layoutParams = RecyclerView.LayoutParams(width, height).apply {
                    marginEnd = (s.cardSpacingDp * density).toInt()
                    topMargin = (6 * density).toInt(); bottomMargin = (6 * density).toInt()
                }
                title.text = if (item.inputId != null) "${item.label}" else item.label
                title.visibility = when (s.titleMode) { 2 -> View.GONE; 1 -> View.INVISIBLE; else -> View.VISIBLE }
                if (item.packageName != null) {
                    val bmp = IconCache.get(itemView.context, item.packageName, (120 * scale * density).toInt(), (72 * scale * density).toInt())
                    if (bmp != null) icon.setImageBitmap(bmp) else icon.setImageResource(R.drawable.ic_launcher)
                } else {
                    icon.setImageResource(R.drawable.ic_input)
                }
                applyBackground(focused = false)
                itemView.setOnClickListener { onClick(item) }
                itemView.setOnLongClickListener { onLongClick(row, item); true }
                itemView.setOnFocusChangeListener { v, hasFocus ->
                    applyBackground(hasFocus)
                    if (s.titleMode == 1) title.visibility = if (hasFocus) View.VISIBLE else View.INVISIBLE
                    v.animate().cancel()
                    v.animate().scaleX(if (hasFocus) 1.07f else 1f).scaleY(if (hasFocus) 1.07f else 1f)
                        .setDuration(120).start()
                    v.elevation = if (hasFocus && s.focusGlow) 10f * density else 0f
                    v.bringToFront()
                }
            }
            private fun applyBackground(focused: Boolean) {
                val density = itemView.resources.displayMetrics.density
                itemView.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = s.cornerRadiusDp * density
                    setColor(if (focused) Color.argb(235, 38, 48, 64) else Color.argb(190, 18, 24, 34))
                    if (focused) setStroke((2.5f * density).toInt(), Color.WHITE)
                    else setStroke((1f * density).toInt(), Color.argb(70, 255, 255, 255))
                }
            }
            fun unbind() {
                icon.setImageDrawable(null)
                itemView.setOnClickListener(null)
                itemView.setOnLongClickListener(null)
                itemView.onFocusChangeListener = null
                itemView.animate().cancel()
                itemView.scaleX = 1f; itemView.scaleY = 1f
            }
        }
    }
}
