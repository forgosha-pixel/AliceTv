package com.example.alicetv

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide

class MovieAdapter(
    private val rows: List<SearchRow>,
    private val onClick: (SearchRow.Card) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_CARD = 1
    }

    override fun getItemViewType(position: Int): Int {
        return when (rows[position]) {
            is SearchRow.Header -> TYPE_HEADER
            is SearchRow.Card -> TYPE_CARD
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderVH(inflater.inflate(R.layout.item_group_header, parent, false))
        } else {
            CardVH(inflater.inflate(R.layout.item_movie_card, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is SearchRow.Header -> (holder as HeaderVH).bind(row)
            is SearchRow.Card -> (holder as CardVH).bind(row)
        }
    }

    override fun getItemCount(): Int = rows.size

    class HeaderVH(view: View) : RecyclerView.ViewHolder(view) {
        private val tvGroupTitle: TextView = view.findViewById(R.id.tvGroupTitle)
        fun bind(header: SearchRow.Header) {
            tvGroupTitle.text = header.title
        }
    }

    inner class CardVH(view: View) : RecyclerView.ViewHolder(view) {
        private val tvSourceBadge: TextView = view.findViewById(R.id.tvSourceBadge)
        private val tvTitle: TextView = view.findViewById(R.id.tvTitle)
        private val tvSubtitle: TextView = view.findViewById(R.id.tvSubtitle)
        private val tvActionHint: TextView = view.findViewById(R.id.tvActionHint)
        private val ivPoster: ImageView = view.findViewById(R.id.ivPoster)

        fun bind(card: SearchRow.Card) {
            tvSourceBadge.text = card.sourceBadge
            tvTitle.text = card.movie.title

            val parts = mutableListOf<String>()
            if (card.movie.year.isNotEmpty()) parts.add(card.movie.year)
            if (card.movie.genre.isNotEmpty()) parts.add(card.movie.genre)
            tvSubtitle.text = parts.joinToString(" • ")

            tvActionHint.text = "Открыть в: ${card.sourceName}"

            if (card.movie.posterUrl.isNotEmpty()) {
                Glide.with(ivPoster.context)
                    .load(card.movie.posterUrl)
                    .placeholder(R.drawable.bg_poster)
                    .error(R.drawable.bg_poster)
                    .centerCrop()
                    .into(ivPoster)
            } else {
                ivPoster.setImageResource(R.drawable.bg_poster)
            }

            itemView.setOnClickListener {
                onClick(card)
            }
        }
    }
}
