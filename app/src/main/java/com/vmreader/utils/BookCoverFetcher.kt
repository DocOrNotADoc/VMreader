package com.vmreader.utils

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.DrawableResult
import coil.request.Options
import com.vmreader.model.Book
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

class BookCoverFetcher(
    private val book: Book,
    private val options: Options
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        return withContext(Dispatchers.IO) {
            try {
                when (book.format) {
                    "EPUB" -> fetchEpubCover(book.path)
                    "PDF" -> fetchPdfCover(book.path)
                    "CBZ" -> fetchCbzCover(book.path)
                    "FB2", "FB2.ZIP" -> fetchFb2Cover(book.path)
                    else -> null
                }
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        }
    }

    private fun fetchEpubCover(path: String): FetchResult? {
        // Optimized: Use ZipFile to find cover image without parsing entire book
        try {
            val zipFile = ZipFile(path)
            
            // 1. Find META-INF/container.xml
            val containerEntry = zipFile.getEntry("META-INF/container.xml")
            if (containerEntry != null) {
                 val containerStream = zipFile.getInputStream(containerEntry)
                 // Parse XML (lightweight) to find OPF path
                 val containerXml = containerStream.bufferedReader().use { it.readText() }
                 val opfPath = getOpfPath(containerXml)
                 
                 if (opfPath != null) {
                     val opfEntry = zipFile.getEntry(opfPath)
                     if (opfEntry != null) {
                         val opfStream = zipFile.getInputStream(opfEntry)
                         val opfXml = opfStream.bufferedReader().use { it.readText() }
                         val coverHref = getCoverHrefFromOpf(opfXml)
                         
                         if (coverHref != null) {
                             // Resolve relative path
                             val opfDir = File(opfPath).parent ?: ""
                             val coverPath = if (opfDir.isNotEmpty()) "$opfDir/$coverHref" else coverHref
                             val cleanCoverPath = coverPath.replace("\\", "/") // Zip entries use /
                             
                             val coverEntry = zipFile.getEntry(cleanCoverPath) ?: zipFile.getEntry(coverHref)
                             
                             if (coverEntry != null) {
                                  val stream = zipFile.getInputStream(coverEntry)
                                  val bitmap = BitmapFactory.decodeStream(stream)
                                  zipFile.close()
                                  return coil.fetch.DrawableResult(
                                      drawable = android.graphics.drawable.BitmapDrawable(android.content.res.Resources.getSystem(), bitmap),
                                      isSampled = true,
                                      dataSource = DataSource.DISK
                                  )
                             }
                         }
                     }
                 }
            }
            zipFile.close()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }
    
    // Simple regex/string parse to avoid heavy XML overhead for just one attribute
    private fun getOpfPath(containerXml: String): String? {
        // <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
        val start = containerXml.indexOf("full-path=\"")
        if (start != -1) {
            val end = containerXml.indexOf("\"", start + 11)
            if (end != -1) return containerXml.substring(start + 11, end)
        }
        return null
    }
    
    private fun getCoverHrefFromOpf(opfXml: String): String? {
        // Method 1: <item id="cover" href="cover.jpg" ... />
        // Find item with properties="cover-image" or id="cover"
        // Regex is fragile but fast for this specific task
        
        // 1. Look for manifest item with property cover-image
        // <item ... properties="cover-image" href="images/cover.jpg" ... />
        // Or <reference type="cover" href="..." /> in guide (less reliable for image extraction usually points to html)
        // Or <meta name="cover" content="cover-id" /> then find item with id
        
        // Check meta name="cover"
        // <meta name="cover" content="my-cover-image" />
        val metaCoverRegex = "<meta\\s+name=\"cover\"\\s+content=\"([^\"]+)\"".toRegex()
        val match = metaCoverRegex.find(opfXml)
        if (match != null) {
            val coverId = match.groupValues[1]
            // Find item with this id
            // <item id="coverId" href="path" ... />
            val itemRegex = "<item\\s+.*id=\"$coverId\".*href=\"([^\"]+)\"".toRegex()
            val itemMatch = itemRegex.find(opfXml) ?: "<item\\s+.*href=\"([^\"]+)\".*id=\"$coverId\"".toRegex().find(opfXml)
            if (itemMatch != null) return itemMatch.groupValues[1]
        }
        
        return null
    }

    private fun fetchPdfCover(path: String): FetchResult? {
        val file = File(path)
        val fileDescriptor = android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = android.graphics.pdf.PdfRenderer(fileDescriptor)
        
        if (renderer.pageCount > 0) {
            val page = renderer.openPage(0)
            // Fix: Close page/renderer in try-finally or ensure closed
            try {
                // Render to bitmap (thumbnail size)
                val bitmap = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888) // Aspect ratio roughly A4
                page.render(bitmap, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                return coil.fetch.DrawableResult(
                    drawable = android.graphics.drawable.BitmapDrawable(android.content.res.Resources.getSystem(), bitmap),
                    isSampled = true,
                    dataSource = DataSource.DISK
                )
            } finally {
                page.close()
                renderer.close()
                fileDescriptor.close()
            }
        }
        renderer.close()
        fileDescriptor.close()
        return null
    }

    private fun fetchCbzCover(path: String): FetchResult? {
        val zipFile = ZipFile(path)
        val entries = zipFile.entries()
        
        // Find first image
        // Optimized: Don't iterate all if possible? No, finding first alphabetical usually requires iteration or getting names
        // But iterating entries is fast usually (just directory scan)
        
        var bestEntry: java.util.zip.ZipEntry? = null
        var bestName = ""
        
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            val name = entry.name.lowercase()
            if (!entry.isDirectory && (name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png"))) {
                if (bestEntry == null || name < bestName) {
                    bestEntry = entry
                    bestName = name
                }
            }
        }
        
        // Return first alphabetical image
        if (bestEntry != null) {
            val stream = zipFile.getInputStream(bestEntry)
            val bitmap = BitmapFactory.decodeStream(stream)
            zipFile.close()
            return coil.fetch.DrawableResult(
                drawable = android.graphics.drawable.BitmapDrawable(android.content.res.Resources.getSystem(), bitmap),
                isSampled = true,
                dataSource = DataSource.DISK
            )
        }
        
        zipFile.close()
        return null
    }

    private fun fetchFb2Cover(path: String): FetchResult? {
        // Still tricky without full parse
        return null
    }

    class Factory : Fetcher.Factory<Book> {
        override fun create(data: Book, options: Options, imageLoader: ImageLoader): Fetcher {
            return BookCoverFetcher(data, options)
        }
    }
}
