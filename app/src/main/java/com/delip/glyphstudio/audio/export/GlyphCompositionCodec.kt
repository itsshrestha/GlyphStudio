package com.delip.glyphstudio.audio.export

import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Pure-Kotlin encoder/decoder for Nothing Glyph Composer `.ogg` Vorbis metadata tags
 * (per SebiAi/custom-nothing-glyph-tools specification: 60 Hz / 16.666 ms CSV rows,
 * 12-bit 0..4095 intensities, zlib best compression, single-line Base64).
 */
object GlyphCompositionCodec {
    const val PHONE_4A_COLUMNS = 6
    const val PHONE_4A_COMPOSER = "v1-Phone (4a)"

    fun framesToCsv(frames: List<IntArray>, columns: Int = PHONE_4A_COLUMNS): String {
        val sb = StringBuilder(frames.size * columns * 5)
        for (row in frames) {
            for (c in 0 until columns) {
                val v = if (c < row.size) row[c].coerceIn(0, 4095) else 0
                sb.append(v)
                sb.append(',')
            }
            sb.append("\r\n")
        }
        return sb.toString()
    }

    fun compressAndEncode(text: String): String {
        val input = text.toByteArray(Charsets.UTF_8)
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        deflater.setInput(input)
        deflater.finish()
        val out = ByteArrayOutputStream(input.size / 2 + 32)
        val buf = ByteArray(4096)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            out.write(buf, 0, n)
        }
        deflater.end()
        return Base64.getEncoder().encodeToString(out.toByteArray())
    }

    fun decodeAndDecompress(b64: String): String {
        val compressed = Base64.getDecoder().decode(b64.trim())
        val inflater = Inflater()
        inflater.setInput(compressed)
        val out = ByteArrayOutputStream(compressed.size * 4)
        val buf = ByteArray(4096)
        while (!inflater.finished()) {
            val n = inflater.inflate(buf)
            if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
            out.write(buf, 0, n)
        }
        inflater.end()
        return out.toString(Charsets.UTF_8.name())
    }

    fun encodeAuthorTag(frames: List<IntArray>, columns: Int = PHONE_4A_COLUMNS): String {
        return compressAndEncode(framesToCsv(frames, columns))
    }

    fun decodeAuthorTag(b64: String): List<IntArray> {
        val csv = decodeAndDecompress(b64)
        return csv.replace("\r\n", "\n")
            .split('\n')
            .filter { it.isNotBlank() }
            .map { line ->
                line.split(',')
                    .filter { it.isNotBlank() }
                    .map { it.trim().toInt().coerceIn(0, 4095) }
                    .toIntArray()
            }
    }

    /**
     * Encodes optional secondary stream (red indicator intensity @ 60 Hz) for CUSTOM1.
     */
    fun encodeCustom1RedStream(frames: List<IntArray>): String {
        val sb = StringBuilder(frames.size * 6)
        for (row in frames) {
            val red = if (row.size >= 7) row[6].coerceIn(0, 4095) else 0
            sb.append(red).append(",\r\n")
        }
        return compressAndEncode(sb.toString())
    }
}
