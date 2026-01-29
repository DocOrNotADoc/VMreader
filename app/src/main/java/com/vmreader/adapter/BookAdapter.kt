package com.vmreader.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.vmreader.databinding.ItemBookBinding
import com.vmreader.model.Book
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BookAdapter(
    private var books: List<Book>,
    private val onClick: (Book) -> Unit
) : RecyclerView.Adapter<BookAdapter.BookViewHolder>() {

    // Use DiffUtil for better performance if list is large
    fun updateData(newBooks: List<Book>) {
        val diffCallback = object : androidx.recyclerview.widget.DiffUtil.Callback() {
            override fun getOldListSize() = books.size
            override fun getNewListSize() = newBooks.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                return books[oldItemPosition].path == newBooks[newItemPosition].path
            }
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                return books[oldItemPosition] == newBooks[newItemPosition]
            }
        }
        val diffResult = androidx.recyclerview.widget.DiffUtil.calculateDiff(diffCallback)
        books = newBooks
        diffResult.dispatchUpdatesTo(this)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): BookViewHolder {
        val binding = ItemBookBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return BookViewHolder(binding)
    }

    override fun onBindViewHolder(holder: BookViewHolder, position: Int) {
        holder.bind(books[position])
    }

    override fun getItemCount(): Int = books.size

    inner class BookViewHolder(private val binding: ItemBookBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(book: Book) {
            binding.title.text = book.title
            binding.format.text = book.format
            val date = Date(book.lastModified * 1000)
            binding.date.text = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(date)
            
            // Load Cover
            binding.icon.load(book) {
                crossfade(true)
                placeholder(android.R.drawable.ic_menu_agenda) 
                error(android.R.drawable.ic_menu_agenda)
            }
            
            binding.root.setOnClickListener { onClick(book) }
        }
    }
}
