package com.vmreader.repository

import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.vmreader.model.Book
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class LibraryRepository(private val context: Context) {

    suspend fun getBooks(): List<Book> = withContext(Dispatchers.IO) {
        val books = mutableListOf<Book>()
        
        // Scan standard directories (non-recursive full scan is slow, MediaStore is better but limited)
        // Here we do a mixed approach: MediaStore for documents, and maybe a simple manual scan of "Downloads" / "Documents"
        
        // 1. MediaStore Scan (Files table)
        // Requires Read Permission
        
        val projection = arrayOf(
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.DATA,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED
        )
        
        // Simple MIME type filter? Hard to catch all ebook formats via MIME.
        // Better to filter by extension in query or post-process.
        
        val cursor = context.contentResolver.query(
            MediaStore.Files.getContentUri("external"),
            projection,
            null,
            null,
            "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"
        )
        
        cursor?.use {
            val nameCol = it.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
            val pathCol = it.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATA)
            val sizeCol = it.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
            val dateCol = it.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)
            
            while (it.moveToNext()) {
                val name = it.getString(nameCol) ?: continue
                val path = it.getString(pathCol) ?: continue
                val size = it.getLong(sizeCol)
                val date = it.getLong(dateCol)
                
                if (isBookFormat(name)) {
                    books.add(Book(name, path, getFormat(name), size, date))
                }
            }
        }
        
        return@withContext books
    }

    private fun isBookFormat(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".pdf") || 
               lower.endsWith(".epub") || 
               lower.endsWith(".fb2") || 
               lower.endsWith(".fb2.zip") || 
               lower.endsWith(".cbz") || 
               lower.endsWith(".cbr") || 
               lower.endsWith(".txt") || 
               lower.endsWith(".md") ||
               lower.endsWith(".docx") || 
               lower.endsWith(".html") ||
               lower.endsWith(".mobi") ||
               lower.endsWith(".azw") ||
               lower.endsWith(".azw3")
    }

    private fun getFormat(name: String): String {
        return name.substringAfterLast('.', "UNK").uppercase()
    }
}
