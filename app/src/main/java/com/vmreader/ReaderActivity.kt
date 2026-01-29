package com.vmreader

import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.vmreader.databinding.ActivityReaderBinding
import io.noties.markwon.Markwon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

class ReaderActivity : AppCompatActivity() {

    private lateinit var binding: ActivityReaderBinding
    private lateinit var markwon: Markwon

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReaderBinding.inflate(layoutInflater)
        setContentView(binding.root)
        
        // Hide ActionBar for immersive reading (optional, keep it for now for title)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        markwon = Markwon.create(this)

        intent.data?.let { uri ->
            loadContent(uri)
        } ?: run {
            Toast.makeText(this, "No file provided", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressed()
        return true
    }

    private fun loadContent(uri: Uri) {
        binding.progressBar.visibility = View.VISIBLE
        binding.scrollView.visibility = View.GONE

        // Detect type simply by extension or mime type
        val mimeType = contentResolver.getType(uri)
        val fileName = getFileName(uri)
        title = fileName

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // For Phase 1: Text and MD
                // Phase 2: PDF
                val isPdf = fileName.endsWith(".pdf", ignoreCase = true) || mimeType == "application/pdf"
                val isMarkdown = fileName.endsWith(".md", ignoreCase = true) || mimeType == "text/markdown"

                if (isPdf) {
                    withContext(Dispatchers.Main) {
                        try {
                            binding.pdfView.visibility = View.VISIBLE
                            binding.scrollView.visibility = View.GONE
                            binding.pdfView.fromUri(uri)
                                .enableSwipe(true)
                                .swipeHorizontal(false)
                                .enableDoubletap(true)
                                .defaultPage(0)
                                .enableAnnotationRendering(false)
                                .password(null)
                                .scrollHandle(null)
                                .enableAntialiasing(true)
                                .spacing(0)
                                .load()
                            binding.progressBar.visibility = View.GONE
                        } catch (e: Exception) {
                            Log.e("ReaderActivity", "Error loading PDF", e)
                            Toast.makeText(this@ReaderActivity, "Error loading PDF", Toast.LENGTH_SHORT).show()
                            binding.progressBar.visibility = View.GONE
                        }
                    }
                    return@launch
                }

                // Phase 3: EPUB & FB2
                val isEpub = fileName.endsWith(".epub", ignoreCase = true) || mimeType == "application/epub+zip"
                val isFb2 = fileName.endsWith(".fb2", ignoreCase = true)
                val isFb2Zip = fileName.endsWith(".fb2.zip", ignoreCase = true)
                
                if (isEpub) {
                    try {
                        val inputStream = contentResolver.openInputStream(uri)
                        val book = nl.siegmann.epublib.epub.EpubReader().readEpub(inputStream)
                        
                        // Basic: Load first spine resource
                        val spine = book.spine
                        if (spine.size() > 0) {
                             val resource = spine.getResource(0)
                             val htmlData = String(resource.data, java.nio.charset.StandardCharsets.UTF_8)
                             
                             withContext(Dispatchers.Main) {
                                 binding.pdfView.visibility = View.GONE
                                 binding.scrollView.visibility = View.GONE
                                 binding.webView.visibility = View.VISIBLE
                                 binding.viewPager.visibility = View.GONE
                                 
                                 val fontSize = com.vmreader.utils.PrefsManager(this@ReaderActivity).fontSize.toInt()
                                 // Inject font size style into existing HTML? Alternatively, use WebSettings (textZoom)
                                 binding.webView.settings.textZoom = (fontSize / 16.0 * 100).toInt() // Standard is around 16px?
                                 binding.webView.settings.javaScriptEnabled = true
                                 binding.webView.loadDataWithBaseURL(null, htmlData, "text/html", "UTF-8", null)
                                 
                                 Toast.makeText(this@ReaderActivity, "EPUB loaded: " + book.title, Toast.LENGTH_SHORT).show()
                                 binding.progressBar.visibility = View.GONE
                             }
                        }
                    } catch (e: Exception) {
                        Log.e("ReaderActivity", "Error loading EPUB", e)
                        withContext(Dispatchers.Main) {
                             Toast.makeText(this@ReaderActivity, "Error loading EPUB: ${e.message}", Toast.LENGTH_LONG).show()
                             binding.progressBar.visibility = View.GONE
                        }
                    }
                    return@launch
                }

                if (isFb2 || isFb2Zip) {
                    try {
                         val inputStream = if (isFb2Zip) {
                             val zipStream = java.util.zip.ZipInputStream(contentResolver.openInputStream(uri))
                             zipStream.nextEntry // Assume first entry is the fb2 file
                             zipStream
                         } else {
                             contentResolver.openInputStream(uri)
                         }

                         val fb2Book = com.vmreader.parser.Fb2Parser().parse(inputStream!!)
                         
                         withContext(Dispatchers.Main) {
                             binding.pdfView.visibility = View.GONE
                             binding.scrollView.visibility = View.GONE
                             binding.webView.visibility = View.VISIBLE
                             binding.viewPager.visibility = View.GONE
                             
                             val fontSize = com.vmreader.utils.PrefsManager(this@ReaderActivity).fontSize.toInt()
                             // Basic styling for FB2 with dynamic font size
                             val htmlContent = "<html><head><style>body { font-size: ${fontSize}px; line-height: 1.5; padding: 16px; }</style></head><body>${fb2Book.body}</body></html>"
                             
                             binding.webView.loadDataWithBaseURL(null, htmlContent, "text/html", "UTF-8", null)
                             
                             if (fb2Book.title.isNotEmpty()) {
                                 title = fb2Book.title
                             }
                             binding.progressBar.visibility = View.GONE
                         }

                    } catch (e: Exception) {
                        Log.e("ReaderActivity", "Error loading FB2", e)
                         withContext(Dispatchers.Main) {
                             Toast.makeText(this@ReaderActivity, "Error loading FB2: ${e.message}", Toast.LENGTH_LONG).show()
                             binding.progressBar.visibility = View.GONE
                         }
                    }
                    return@launch
                }
                
                     return@launch
                }

                // Phase 4: Comics (CBZ & CBR)
                val isCbz = fileName.endsWith(".cbz", ignoreCase = true) || mimeType == "application/x-cbz" || mimeType == "application/zip"
                val isCbr = fileName.endsWith(".cbr", ignoreCase = true) || mimeType == "application/x-cbr" || mimeType == "application/x-rar-compressed"
                
                if (isCbz || isCbr) {
                     try {
                         // Unzip/Unrar to cache directory
                         val cacheDir = File(cacheDir, "comic_cache")
                         if (cacheDir.exists()) cacheDir.deleteRecursively()
                         cacheDir.mkdirs()
                         
                         val inputStream = contentResolver.openInputStream(uri)
                         val imageFiles = mutableListOf<File>()
                         
                         if (isCbz) {
                             val zipStream = java.util.zip.ZipInputStream(inputStream)
                             var entry = zipStream.nextEntry
                             while(entry != null) {
                                 if (!entry.isDirectory && (entry.name.endsWith(".jpg", true) || entry.name.endsWith(".png", true) || entry.name.endsWith(".jpeg", true))) {
                                     val outFile = File(cacheDir, File(entry.name).name)
                                     val fos = java.io.FileOutputStream(outFile)
                                     zipStream.copyTo(fos)
                                     fos.close()
                                     imageFiles.add(outFile)
                                 }
                                 entry = zipStream.nextEntry
                             }
                             zipStream.close()
                         } else if (isCbr) {
                             // Copy stream to temp file because Junrar needs File or InputStream (but standard Archive preferred)
                             // Junrar 7.x supports InputStream via Archive?
                             // Easiest is to copy Uri to temp file
                             val tempRar = File.createTempFile("comic", ".rar", cacheDir)
                             val fos = java.io.FileOutputStream(tempRar)
                             inputStream?.copyTo(fos)
                             fos.close()
                             inputStream?.close()
                             
                             val archive = com.github.junrar.Archive(tempRar)
                             val fileHeaders = archive.fileHeaders
                             for (header in fileHeaders) {
                                  val name = header.fileNameString
                                  if (!header.isDirectory && (name.endsWith(".jpg", true) || name.endsWith(".png", true) || name.endsWith(".jpeg", true))) {
                                      val outFile = File(cacheDir, File(name).name)
                                      val outStream = java.io.FileOutputStream(outFile)
                                      archive.extractFile(header, outStream)
                                      outStream.close()
                                      imageFiles.add(outFile)
                                  }
                             }
                             archive.close()
                             tempRar.delete() // cleanup
                         }
                         
                         // Sort files
                         imageFiles.sort()
                         
                         withContext(Dispatchers.Main) {
                             binding.pdfView.visibility = View.GONE
                             binding.scrollView.visibility = View.GONE
                             binding.webView.visibility = View.GONE
                             binding.viewPager.visibility = View.VISIBLE
                             
                             val adapter = com.vmreader.adapter.ComicAdapter(imageFiles)
                             binding.viewPager.adapter = adapter
                             
                             Toast.makeText(this@ReaderActivity, "Comic loaded: ${imageFiles.size} pages", Toast.LENGTH_SHORT).show()
                             binding.progressBar.visibility = View.GONE
                         }
                         
                     } catch (e: Exception) {
                        Log.e("ReaderActivity", "Error loading Comic", e)
                         withContext(Dispatchers.Main) {
                             Toast.makeText(this@ReaderActivity, "Error loading Comic: ${e.message}", Toast.LENGTH_LONG).show()
                             binding.progressBar.visibility = View.GONE
                         }
                     }
                     return@launch
                }

                // Phase 5: HTML
                val isHtml = fileName.endsWith(".html", ignoreCase = true) || fileName.endsWith(".htm", ignoreCase = true) || mimeType == "text/html"
                
                if (isHtml) {
                     val text = readTextFromUri(uri)
                     withContext(Dispatchers.Main) {
                         binding.pdfView.visibility = View.GONE
                         binding.scrollView.visibility = View.GONE
                         binding.viewPager.visibility = View.GONE
                         binding.webView.visibility = View.VISIBLE
                         
                         val fontSize = com.vmreader.utils.PrefsManager(this@ReaderActivity).fontSize.toInt()
                         binding.webView.settings.textZoom = (fontSize / 16.0 * 100).toInt()
                         binding.webView.settings.javaScriptEnabled = true
                         // Load as data to allow access
                         binding.webView.loadDataWithBaseURL(null, text, "text/html", "UTF-8", null)
                         
                         binding.progressBar.visibility = View.GONE
                     }
                     return@launch
                }

                // Phase 6: DOCX (Text Extraction)
                val isDocx = fileName.endsWith(".docx", ignoreCase = true) || mimeType == "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

                // Helper to get stream
                fun getStream(uri: Uri): java.io.InputStream? {
                     return if (uri.scheme == "file") {
                         java.io.FileInputStream(File(uri.path!!))
                     } else {
                         contentResolver.openInputStream(uri)
                     }
                }

                if (isDocx) {
                    try {
                        val inputStream = getStream(uri)
                        val zipStream = java.util.zip.ZipInputStream(inputStream)
                        var entry = zipStream.nextEntry
                        val sb = StringBuilder()
                        
                        while(entry != null) {
                            if (entry.name == "word/document.xml") {
                                // Parse XML content
                                val parser = android.util.Xml.newPullParser()
                                parser.setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                                parser.setInput(zipStream, null)
                                
                                var eventType = parser.eventType
                                while (eventType != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                                    if(eventType == org.xmlpull.v1.XmlPullParser.START_TAG && parser.name == "w:p") {
                                        sb.append("\n\n") // New paragraph
                                    }
                                    if(eventType == org.xmlpull.v1.XmlPullParser.TEXT) {
                                        sb.append(parser.text)
                                    }
                                    eventType = parser.next()
                                }
                                break 
                            }
                            entry = zipStream.nextEntry
                        }
                        zipStream.close()
                        
                        withContext(Dispatchers.Main) {
                            val fontSize = com.vmreader.utils.PrefsManager(this@ReaderActivity).fontSize
                            // Use TextView for simple text extraction
                            binding.contentView.textSize = fontSize
                            binding.contentView.text = sb.toString()
                            
                            binding.pdfView.visibility = View.GONE
                            binding.scrollView.visibility = View.VISIBLE
                            binding.webView.visibility = View.GONE
                            binding.viewPager.visibility = View.GONE
                            binding.progressBar.visibility = View.GONE
                        }
                    } catch (e: Exception) {
                        Log.e("ReaderActivity", "Error loading DOCX", e)
                        withContext(Dispatchers.Main) {
                            Toast.makeText(this@ReaderActivity, "Error loading DOCX: ${e.message}", Toast.LENGTH_LONG).show()
                            binding.progressBar.visibility = View.GONE
                        }
                    }
                    return@launch
                }
                
                // Phase 3: MOBI / AZW
                val isMobi = fileName.endsWith(".mobi", ignoreCase = true) || fileName.endsWith(".azw", ignoreCase = true) || fileName.endsWith(".azw3", ignoreCase = true)
                
                if (isMobi) {
                    try {
                        val inputStream = getStream(uri)
                        val text = if (inputStream != null) {
                            com.vmreader.parser.MobiParser().parse(inputStream)
                        } else "Failed to open file"
                        inputStream?.close()
                        
                         withContext(Dispatchers.Main) {
                             val fontSize = com.vmreader.utils.PrefsManager(this@ReaderActivity).fontSize
                             
                             // Detect if text is actually HTML (Mobi often wraps HTML)
                             if (text.contains("<html>") || text.contains("<body")) {
                                 // Render as HTML
                                 binding.pdfView.visibility = View.GONE
                                 binding.scrollView.visibility = View.GONE
                                 binding.viewPager.visibility = View.GONE
                                 binding.webView.visibility = View.VISIBLE
                                 
                                 binding.webView.settings.textZoom = (fontSize / 16.0 * 100).toInt()
                                 binding.webView.settings.javaScriptEnabled = true
                                 binding.webView.loadDataWithBaseURL(null, text, "text/html", "UTF-8", null)
                             } else {
                                 // Render as Text
                                 binding.contentView.textSize = fontSize
                                 binding.contentView.text = text
                                 
                                 binding.pdfView.visibility = View.GONE
                                 binding.scrollView.visibility = View.VISIBLE
                                 binding.webView.visibility = View.GONE
                                 binding.viewPager.visibility = View.GONE
                             }
                             binding.progressBar.visibility = View.GONE
                         }
                    } catch (e: Exception) {
                         Log.e("ReaderActivity", "Error loading MOBI", e)
                         withContext(Dispatchers.Main) {
                             Toast.makeText(this@ReaderActivity, "Error loading MOBI: ${e.message}", Toast.LENGTH_LONG).show()
                             binding.progressBar.visibility = View.GONE
                         }
                    }
                    return@launch
                }

                val text = readTextFromUri(uri)

                withContext(Dispatchers.Main) {
                    val fontSize = com.vmreader.utils.PrefsManager(this@ReaderActivity).fontSize
                    
                    if (isMarkdown) {
                        // Markwon doesn't easily support dynamic font size change on the fly without re-configuration or spans.
                        // Simple hack: set text size on TextView, Markwon respects it for base text
                        binding.contentView.textSize = fontSize
                        markwon.setMarkdown(binding.contentView, text)
                    } else {
                        binding.contentView.textSize = fontSize
                        binding.contentView.text = text
                    }
                    binding.pdfView.visibility = View.GONE
                    binding.scrollView.visibility = View.VISIBLE
                    binding.webView.visibility = View.GONE
                    binding.viewPager.visibility = View.GONE
                    binding.progressBar.visibility = View.GONE
                }
            } catch (e: Exception) {
                Log.e("ReaderActivity", "Error loading file", e)
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@ReaderActivity, "Error loading file: ${e.message}", Toast.LENGTH_LONG).show()
                    binding.progressBar.visibility = View.GONE
                }
            }
        }
    }

    private fun readTextFromUri(uri: Uri): String {
        val stringBuilder = StringBuilder()
        val inputStream = try {
            if (uri.scheme == "file") {
                java.io.FileInputStream(File(uri.path!!))
            } else {
                contentResolver.openInputStream(uri)
            }
        } catch (e: Exception) {
            null
        }

        inputStream?.use { stream ->
            BufferedReader(InputStreamReader(stream)).use { reader ->
                var line: String? = reader.readLine()
                while (line != null) {
                    stringBuilder.append(line).append("\n")
                    line = reader.readLine()
                }
            }
        }
        return stringBuilder.toString()
    }

    private fun getFileName(uri: Uri): String {
        // Simple fallback
        return uri.path?.substringAfterLast('/') ?: "Unknown Document"
    }
    
    private fun getStream(uri: Uri): java.io.InputStream? {
         return if (uri.scheme == "file") {
             java.io.FileInputStream(File(uri.path!!))
         } else {
             contentResolver.openInputStream(uri)
         }
    }
}
