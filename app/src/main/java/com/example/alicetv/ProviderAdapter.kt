
package com.example.alicetv

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class ProviderAdapter(
    private val context: Context,
    private val providers: List<TvProvider>,
    private val installedMap: Map<String, Boolean>,
    private val selected: MutableSet<String>,
    private val onChange: () -> Unit
) : RecyclerView.Adapter<ProviderAdapter.VH>() {

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val cb: CheckBox = view.findViewById(android.R.id.checkbox)
        val title: TextView = view.findViewById(android.R.id.text1)
        val subtitle: TextView = view.findViewById(android.R.id.text2)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val ll = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(24, 16, 24, 16)
            isFocusable = true
            isFocusableInTouchMode = true
            layoutParams = RecyclerView.LayoutParams(
                RecyclerView.LayoutParams.MATCH_PARENT,
                RecyclerView.LayoutParams.WRAP_CONTENT
            )
        }
        val cb = CheckBox(context).apply { id = android.R.id.checkbox }
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val title = TextView(context).apply {
            id = android.R.id.text1
            setTextColor(0xFFF8FAFC.toInt())
            textSize = 20f
        }
        val subtitle = TextView(context).apply {
            id = android.R.id.text2
            setTextColor(0xFF94A3B8.toInt())
            textSize = 14f
        }
        texts.addView(title)
        texts.addView(subtitle)
        ll.addView(cb)
        ll.addView(texts)
        return VH(ll)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val p = providers[position]
        val installed = installedMap[p.id] == true
        holder.title.text = p.name
        holder.subtitle.text = if (installed) "установлено • ${p.packageName}" else "не установлено"
        holder.cb.isChecked = selected.contains(p.id)
        holder.cb.isEnabled = installed
        holder.itemView.alpha = if (installed) 1f else 0.4f

        holder.itemView.setOnClickListener {
            if (!installed) return@setOnClickListener
            if (selected.contains(p.id)) selected.remove(p.id) else selected.add(p.id)
            holder.cb.isChecked = selected.contains(p.id)
            onChange()
        }
    }

    override fun getItemCount(): Int = providers.size
}
