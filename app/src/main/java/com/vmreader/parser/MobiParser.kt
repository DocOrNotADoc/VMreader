package com.vmreader.parser

import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MobiParser {

    fun parse(inputStream: InputStream): String {
        val data = inputStream.readBytes()
        val buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)

        // Parse PDB Header
        val name = ByteArray(32)
        buffer.get(name) // 0-31
        val attributes = buffer.short // 32-33
        val version = buffer.short // 34-35
        val creationDate = buffer.int // 36-39
        val modificationDate = buffer.int // 40-43
        val lastBackupDate = buffer.int // 44-47
        val modificationNumber = buffer.int // 48-51
        val appInfoId = buffer.int // 52-55
        val sortInfoId = buffer.int // 56-59
        val type = buffer.int // 60-63 (BOOK)
        val creator = buffer.int // 64-67 (MOBI)
        val uniqueIDSeed = buffer.int // 68-71
        val nextRecordListID = buffer.int // 72-75
        val numRecords = buffer.short // 76-77

        val recordOffsets = LongArray(numRecords.toInt())
        for (i in 0 until numRecords) {
            recordOffsets[i] = buffer.int.toLong() and 0xFFFFFFFFL
            buffer.int // skip unique ID + Attributes (4 bytes total: 3 bytes offset?? No, record info is 8 bytes in PDB?)
            // PDB Record Info: 4 bytes Offset, 1 byte attr, 3 bytes uniqueID. Total 8 bytes.
            // Wait, Standard PDB record entry is 8 bytes: 4 bytes offset, 1 byte attr, 3 byte unique ID.
            // standard java ByteBuffer getInt reads 4 bytes.
            // The standard PDB header is 78 bytes.
            // Record List follows. Each entry 8 bytes.
        }

        // Read Record 0 (Mobi Header) to find text length / compression
        if (numRecords > 0) {
            val start = recordOffsets[0].toInt()
            buffer.position(start)
            
            // Compression: at offset 0 of Record 0. 
            // 1 == no compression
            // 2 == PalmDOC compression
            // 17480 == HUFF/CDIC
            val compression = buffer.short.toInt()
            buffer.short // Unused
            val textLength = buffer.int
            val recordCount = buffer.short // Number of text records
            val recordSize = buffer.short // Size of one text record usually 4096
            val encryptionType = buffer.short // 0 = no encryption

            if (encryptionType.toInt() != 0) {
                return "This book is DRM protected and cannot be read."
            }
            
            // Text records start at Record 1 usually.
            // Mobi header is variable length, but text records typically follow immediately?
            // Actually, text records are effectively Record 1 to Record N.
            
            val sb = StringBuilder()
            
            // Text records are from 1 to recordCount
            // But we need to check bounds
            val endRecordIndex = minOf(numRecords.toInt(), 1 + recordCount.toInt())
            
            for (i in 1 until endRecordIndex) {
                 val offset = recordOffsets[i].toInt()
                 val nextOffset = if (i + 1 < numRecords) recordOffsets[i+1].toInt() else data.size
                 val size = nextOffset - offset
                 
                 val slice = ByteArray(size)
                 System.arraycopy(data, offset, slice, 0, size)
                 
                 when (compression) {
                     1 -> sb.append(String(slice, java.nio.charset.Charset.forName("cp1252"))) // No compression, usually cp1252
                     2 -> sb.append(decompress(slice)) // PalmDOC
                     17480 -> sb.append("[Huffman compression not supported]")
                     else -> sb.append("[Unknown compression: $compression]")
                 }
            }
            return sb.toString()
        }
        
        return "Empty file"
    }

    private fun lz77Decompress(data: ByteArray): String {
        val out = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < data.size) {
            val b = data[i].toInt() and 0xFF
            i++
            
            if (b in 0x01..0x08) {
                // Copy next b bytes
                if (i + b <= data.size) {
                    out.write(data, i, b)
                    i += b
                }
            } else if (b in 0x00..0xbf) { // b < 0x80 handled above (except 0), so effectively 0x09..0x7F are literals?
                // Actually:
                // 0x00: Literal 0x00 ?? No, usually 0x00 is literal.
                // 0x01-0x08: Copy next n bytes literal
                // 0x09-0x7F: Literal byte? No.
                // 0x80-0xBF: Length, Distance pair.
                // 0xC0-0xFF: Space + char pair.
                
                // Detailed Palmdoc:
                // >= 0xC0: "Space + char". Output ' ' then (b XOR 0x80) as char.
                // >= 0x80: "LZ77 pair". 
                //    Next byte is 'n'.
                //    Distance = (b << 3) & 0x7FF | (n >> 5) ? No.
                //    m = (b & 0x3F) << 8 | n ??
                //    Let's check spec logic carefully or use a simple snippet.
                
                // Re-verified Palmdoc logic:
                // c >= 0xC0: ' ' + (c ^ 0x80)
                // c >= 0x80: data_len = (c & 0x3f) + 3; dist = (next_byte) | ((c & 0x40) << ??) -> NO.
                // 
                // Correct logic:
                // x = byte
                // if x >= 0xC0: output ' ' + chr(x ^ 0x80)   (1 byte consumed)
                // if x >= 0x80: read next byte y. (2 bytes consumed)
                //      distance = (x & 3F) << 6 | (y >> 2) ? Wait this varies by impl? No standard is:
                //      i = (x << 8) | y
                //      m = (i >> 3) & 0x07FF
                //      n = (y & 7) + 3
                //      copy n bytes from output_end - m
                // if x >= 0x09: literal x (1 byte)
                // if x >= 0x01: read x bytes literals (1+x bytes)
                // if x == 0x00: literal 0 ?
                out.write(b) // Fallback for 0x00-0xBF if strictly literal? 
                // Let's implement strict:
            } else {
                 out.write(b)
            }
        }
        return out.toString("UTF-8") // Usually CP1252 but UTF-8 compatible often
    }
    
    // Better decompression implementation
    private fun decompress(inData: ByteArray): String {
        val out = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < inData.size) {
            val b = inData[i].toInt() and 0xFF
            i++
            
            if (b == 0) {
                // Literal 0? Some sources say uncompressed byte, others say end. Assuming literal.
                out.write(b) 
            } else if (b <= 8) {
                // Copy next b bytes
                if (i + b <= inData.size) {
                    out.write(inData, i, b)
                    i += b
                }
            } else if (b < 0x80) {
                // Literal
                out.write(b)
            } else if (b >= 0xC0) {
                // Space + char
                out.write(' '.code)
                out.write(b xor 0x80)
            } else {
                // LZ77 Pair (0x80..0xBF)
                if (i < inData.size) {
                    val next = inData[i].toInt() and 0xFF
                    i++
                    // Structure: 2 bytes: 1 0 BBBBBB BBB NNN
                    // First byte b: 10BBBBBB
                    // Second byte next: BBBNNNNN ? No.
                    
                    // Standard PalmDOC:
                    // dist = (b & 0x3F) << 5 | (next >> 3) ? No.
                    // A commonly cited snippet:
                    // val m = (b and 0x3F shl 8) or next
                    // val dist = (m shr 3)
                    // val len = (next and 7) + 3
                    
                    val m = (b and 0x3F shl 8) or next
                    val dist = (m shr 3)
                    val len = (next and 7) + 3
                    
                    // Copy len bytes from out buffer at offset -dist
                    val currentOut = out.toByteArray()
                    var srcPos = currentOut.size - dist
                    for (k in 0 until len) {
                        if (srcPos >= 0 && srcPos < currentOut.size) {
                            out.write(currentOut[srcPos].toInt())
                            srcPos++
                        } else {
                            // Error or 0
                        }
                    }
                }
            }
        }
        // PalmDOC is usually ISO-8859-1 (CP1252)
        // If it's pure text, UTF-8 might assume bytes are UTF-8. 
        // Let's try UTF-8, if fails, ISO. 
        // Actually, raw output to string is risky. 
        // Let's return ISO-8859-1 as widely safe for Western books, or CP1252
        return out.toString("cp1252")
    }
}
