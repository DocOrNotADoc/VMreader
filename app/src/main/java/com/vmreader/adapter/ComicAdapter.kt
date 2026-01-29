package com.vmreader.adapter

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.ImageView
import androidx.recyclerview.widget.RecyclerView
import com.vmreader.databinding.ItemComicPageBinding
import coil.load
import java.io.File

class ComicAdapter(private val images: List<Any>) : RecyclerView.Adapter<ComicAdapter.PageViewHolder>() {

    // images can be File or ByteArray or Bitmap.
    // Simple implementation: List<File> (unzipped cache files)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageViewHolder {
        val binding = ItemComicPageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return PageViewHolder(binding)
    }

    override fun onBindViewHolder(holder: PageViewHolder, position: Int) {
        holder.bind(images[position])
    }

    override fun getItemCount(): Int = images.size

    class PageViewHolder(private val binding: ItemComicPageBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(imageSource: Any) {
            binding.imageView.load(imageSource) {
                crossfade(true)
            }
        }
    }
}
