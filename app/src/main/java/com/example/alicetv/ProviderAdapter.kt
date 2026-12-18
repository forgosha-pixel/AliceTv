package com.example.alicetv

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView

class ProviderAdapter(
    private val context: Context,
    private val providers: List<TvProvider>,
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
            gravity = Gravity.CENTER_VERTICAL
            setPadding(24, 16, 24, 16)
            isFocusable = true
            isFocusableInTouchMode = true
            setBackgroundResource(R.drawable.item_bg)
            layoutParams = RecyclerView.LayoutParams(
                RecyclerView.LayoutParams.MATCH_PARENT,
                RecyclerView.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 4, 0, 4)
            }
        }
        val cb = CheckBox(context).apply {
            id = android.R.id.checkbox
            isFocusable = false
        }
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val title = TextView(context).apply {
            id = android.R.id.text1
            setTextColor(ContextCompat.getColorStateList(context, R.color.item_text))
            textSize = 20f
        }
        val subtitle = TextView(context).apply {
            id = android.R.id.text2
            setTextColor(ContextCompat.getColorStateList(context, R.color.item_subtext))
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
        holder.title.text = p.name
        holder.subtitle.text = if (SearchProviders.supportsSearch(p))
            "поиск по названию • ${p.packageName}"
        else
            "только запуск приложения • ${p.packageName}"
        holder.cb.isChecked = selected.contains(p.packageName)

        holder.itemView.setOnClickListener {
            if (selected.contains(p.packageName)) selected.remove(p.packageName)
            else selected.add(p.packageName)
            holder.cb.isChecked = selected.contains(p.packageName)
            onChange()
        }
    }

    override fun getItemCount(): Int = providers.size
}
