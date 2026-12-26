package com.easymock.gps

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.easymock.gps.databinding.ItemFavoriteBinding

class FavoriteAdapter(
    private val onUse: (FavoriteLocation) -> Unit,
    private val onDelete: (FavoriteLocation) -> Unit
) : RecyclerView.Adapter<FavoriteAdapter.Holder>() {

    private val items = mutableListOf<FavoriteLocation>()

    fun submit(list: List<FavoriteLocation>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemFavoriteBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        holder.binding.tvFavName.text = item.name
        val sysTag = if (item.coordSystem == CoordTransform.CoordSystem.GCJ02) "GCJ-02" else "WGS-84"
        holder.binding.tvFavCoord.text = "%.6f, %.6f  ·  %s".format(item.lat, item.lng, sysTag)
        holder.binding.btnFavUse.setOnClickListener { onUse(item) }
        holder.binding.root.setOnClickListener { onUse(item) }
        holder.binding.btnFavDelete.setOnClickListener { onDelete(item) }
    }

    override fun getItemCount(): Int = items.size

    class Holder(val binding: ItemFavoriteBinding) : RecyclerView.ViewHolder(binding.root)
}
