package com.fujimusic.player.data

import com.fujimusic.player.model.LyricLine
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

object LyricsParser {

    private val timeTagRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val offsetRegex = Regex("""\[offset:\s*(-?\d+)\s*]""", RegexOption.IGNORE_CASE)

    fun decodeBytesAuto(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        // BOM detection
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        }
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE)
            }
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
            }
        }
        // Strict UTF-8 validation
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            try {
                String(bytes, Charset.forName("GB18030"))
            } catch (_: Exception) {
                String(bytes, StandardCharsets.UTF_8)
            }
        }
    }

    fun parseLrcText(rawText: String, fallbackDurationMs: Long = 0L): List<LyricLine> {
        if (rawText.isBlank()) return emptyList()

        var offsetMs = 0L
        offsetRegex.find(rawText)?.let { match ->
            offsetMs = match.groupValues[1].toLongOrNull() ?: 0L
        }

        val timedLines = mutableListOf<LyricLine>()
        val rawLines = rawText.replace("\r\n", "\n").replace("\r", "\n").split("\n")

        for (line in rawLines) {
            val matches = timeTagRegex.findAll(line).toList()
            if (matches.isEmpty()) continue
            val text = line.replace(timeTagRegex, "").trim()
            if (text.isEmpty()) continue

            for (match in matches) {
                val min = match.groupValues[1].toLongOrNull() ?: 0L
                val sec = match.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = match.groupValues[3]
                val millis = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> (fracRaw.take(3).toLongOrNull() ?: 0L)
                }
                val totalMs = (min * 60_000L + sec * 1_000L + millis - offsetMs).coerceAtLeast(0L)
                timedLines.add(LyricLine(totalMs, text))
            }
        }

        if (timedLines.isNotEmpty()) {
            return timedLines.sortedBy { it.timeMs }
        }

        // Fallback for plain unsynchronized lyrics with no timestamps
        val plainLines = rawLines
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("[") }
        if (plainLines.size >= 2 && fallbackDurationMs > 0L) {
            val step = (fallbackDurationMs / plainLines.size.coerceAtLeast(1)).coerceAtLeast(2500L)
            return plainLines.mapIndexed { index, text ->
                LyricLine(index * step, text)
            }
        }
        return emptyList()
    }

    /**
     * Lightweight ID3v2.3 / ID3v2.4 USLT frame extractor for embedded MP3 lyrics.
     */
    fun extractEmbeddedLyrics(inputStream: InputStream): String? {
        return try {
            val header = ByteArray(10)
            if (readFully(inputStream, header) < 10) return null
            if (header[0] != 'I'.code.toByte() ||
                header[1] != 'D'.code.toByte() ||
                header[2] != '3'.code.toByte()
            ) {
                return null
            }

            val majorVersion = header[3].toInt() and 0xFF
            if (majorVersion !in 3..4) return null

            val tagSize = syncSafeToInt(header, 6)
            if (tagSize <= 0 || tagSize > 16 * 1024 * 1024) return null

            val tagBytes = ByteArray(tagSize)
            val actualRead = readFully(inputStream, tagBytes)
            if (actualRead <= 10) return null

            var offset = 0
            // Skip extended header if present (bit 6 of flags)
            val flags = header[5].toInt() and 0xFF
            if ((flags and 0x40) != 0 && offset + 4 <= actualRead) {
                val extSize = if (majorVersion == 4) {
                    syncSafeToInt(tagBytes, offset)
                } else {
                    bigEndianToInt(tagBytes, offset) + 4
                }
                offset += extSize.coerceAtLeast(4)
            }

            while (offset + 10 <= actualRead) {
                if (tagBytes[offset] == 0.toByte()) break
                val frameId = String(tagBytes, offset, 4, StandardCharsets.ISO_8859_1)
                val frameSize = if (majorVersion == 4) {
                    syncSafeToInt(tagBytes, offset + 4)
                } else {
                    bigEndianToInt(tagBytes, offset + 4)
                }
                offset += 10
                if (frameSize <= 0 || offset + frameSize > actualRead) break

                if (frameId == "USLT") {
                    val parsed = decodeUsltFrame(tagBytes, offset, frameSize)
                    if (!parsed.isNullOrBlank()) return parsed
                }
                offset += frameSize
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeUsltFrame(data: ByteArray, start: Int, length: Int): String? {
        if (length < 5) return null
        val encoding = data[start].toInt() and 0xFF
        // Bytes 1..3 are language code; descriptor follows up to null terminator
        var pos = start + 4
        val end = start + length

        when (encoding) {
            0 -> { // ISO-8859-1
                while (pos < end && data[pos] != 0.toByte()) pos++
                pos++ // skip terminator
                if (pos >= end) return null
                return decodeBytesAuto(data.copyOfRange(pos, end)).trim()
            }
            1, 2 -> { // UTF-16 with BOM or UTF-16BE
                while (pos + 1 < end && !(data[pos] == 0.toByte() && data[pos + 1] == 0.toByte())) {
                    pos += 2
                }
                pos += 2 // skip 2-byte terminator
                if (pos >= end) return null
                val payload = data.copyOfRange(pos, end)
                val charset = if (encoding == 1) StandardCharsets.UTF_16 else StandardCharsets.UTF_16BE
                return String(payload, charset).trim()
            }
            3 -> { // UTF-8
                while (pos < end && data[pos] != 0.toByte()) pos++
                pos++ // skip terminator
                if (pos >= end) return null
                return String(data, pos, end - pos, StandardCharsets.UTF_8).trim()
            }
            else -> return null
        }
    }

    private fun readFully(stream: InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val read = stream.read(buffer, total, buffer.size - total)
            if (read == -1) break
            total += read
        }
        return total
    }

    private fun syncSafeToInt(b: ByteArray, offset: Int): Int {
        return ((b[offset].toInt() and 0x7F) shl 21) or
            ((b[offset + 1].toInt() and 0x7F) shl 14) or
            ((b[offset + 2].toInt() and 0x7F) shl 7) or
            (b[offset + 3].toInt() and 0x7F)
    }

    private fun bigEndianToInt(b: ByteArray, offset: Int): Int {
        return ((b[offset].toInt() and 0xFF) shl 24) or
            ((b[offset + 1].toInt() and 0xFF) shl 16) or
            ((b[offset + 2].toInt() and 0xFF) shl 8) or
            (b[offset + 3].toInt() and 0xFF)
    }
}
