package com.vmreader.parser

import android.util.Log
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.io.InputStream

data class Fb2Book(
    var title: String = "",
    var body: String = ""
)

class Fb2Parser {

    fun parse(inputStream: InputStream): Fb2Book {
        val book = Fb2Book()
        val parser = Xml.newPullParser()
        try {
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(inputStream, null)
            parser.nextTag()
            book.body = readFeed(parser, book)
        } catch (e: Exception) {
            Log.e("Fb2Parser", "Parse error", e)
            throw IOException("Error parsing FB2", e)
        }
        return book
    }

    private fun readFeed(parser: XmlPullParser, book: Fb2Book): String {
        val htmlBuilder = StringBuilder()
        
        // FB2 root usually <FictionBook>
        parser.require(XmlPullParser.START_TAG, null, "FictionBook")
        
        while (parser.next() != XmlPullParser.END_TAG) {
            if (parser.eventType != XmlPullParser.START_TAG) {
                continue
            }
            val name = parser.name
            // Basic extraction: Description for title, Body for content
            when (name) {
                "description" -> readDescription(parser, book)
                "body" -> htmlBuilder.append(readBody(parser))
                else -> skip(parser)
            }
        }
        return htmlBuilder.toString()
    }

    private fun readDescription(parser: XmlPullParser, book: Fb2Book) {
        while (parser.next() != XmlPullParser.END_TAG) {
             if (parser.eventType != XmlPullParser.START_TAG) continue
             if (parser.name == "title-info") {
                 readTitleInfo(parser, book)
             } else {
                 skip(parser)
             }
        }
    }

    private fun readTitleInfo(parser: XmlPullParser, book: Fb2Book) {
        while (parser.next() != XmlPullParser.END_TAG) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
             if (parser.name == "book-title") {
                 book.title = readText(parser)
             } else {
                 skip(parser)
             }
        }
    }

    private fun readBody(parser: XmlPullParser): String {
        // Convert FB2-specific tags to HTML
        val sb = StringBuilder()
        while (parser.next() != XmlPullParser.END_TAG) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            val tag = parser.name
            when (tag) {
                "section" -> {
                    sb.append("<div class='section'>")
                    sb.append(readBody(parser)) // Recursively read sections
                    sb.append("</div>")
                }
                "title" -> {
                    sb.append("<h2>")
                    sb.append(readSimpleText(parser)) // title usually has <p> inside?
                    sb.append("</h2>")
                }
                "p" -> {
                    sb.append("<p>")
                    sb.append(readText(parser))
                    sb.append("</p>")
                }
                "image" -> {
                   // Skip images for now or handle later
                   skip(parser)
                }
                else -> skip(parser)
            }
        }
        return sb.toString()
    }

    private fun readSimpleText(parser: XmlPullParser): String {
        // Sometimes title has nested <p>, sometimes just text? 
        // Helper to just extract text from a block
        // Actually for recursion to work, readBody handles children. 
        // This is for unexpected structures.
        return readText(parser) 
    }

    private fun readText(parser: XmlPullParser): String {
        var result = ""
        if (parser.next() == XmlPullParser.TEXT) {
            result = parser.text
            parser.nextTag()
        }
        return result
    }

    private fun skip(parser: XmlPullParser) {
        if (parser.eventType != XmlPullParser.START_TAG) {
            throw IllegalStateException()
        }
        var depth = 1
        while (depth != 0) {
            when (parser.next()) {
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.START_TAG -> depth++
            }
        }
    }
}
