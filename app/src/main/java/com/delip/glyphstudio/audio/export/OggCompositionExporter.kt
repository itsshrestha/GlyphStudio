package com.delip.glyphstudio.audio.export

import android.util.Log
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File

/**
 * Encodes a trimmed WAV file to Ogg Vorbis (.ogg) using ffmpeg-kit-audio
 * and embeds Nothing Glyph Composer Vorbis comment tags.
 */
object OggCompositionExporter {
    private const val TAG = "OggExporter"

    fun exportOggWithGlyphTags(
        wavFile: File,
        oggOutput: File,
        title: String,
        frames: List<IntArray>
    ): Result<File> {
        return runCatching {
            if (oggOutput.exists()) oggOutput.delete()

            val authorB64 = GlyphCompositionCodec.encodeAuthorTag(frames)
            val custom1B64 = GlyphCompositionCodec.encodeCustom1RedStream(frames)
            val safeTitle = title.replace("\"", "'").replace("\\", "_")

            val args = arrayOf(
                "-y",
                "-i", wavFile.absolutePath,
                "-c:a", "libvorbis",
                "-q:a", "5",
                "-metadata", "TITLE=$safeTitle",
                "-metadata", "ALBUM=Glyph Studio",
                "-metadata", "COMPOSER=${GlyphCompositionCodec.PHONE_4A_COMPOSER}",
                "-metadata", "CUSTOM2=${GlyphCompositionCodec.PHONE_4A_COLUMNS}",
                "-metadata", "AUTHOR=$authorB64",
                "-metadata", "CUSTOM1=$custom1B64",
                oggOutput.absolutePath
            )

            val session = FFmpegKit.executeWithArguments(args)
            if (!ReturnCode.isSuccess(session.returnCode) || !oggOutput.exists()) {
                val msg = session.failStackTrace ?: session.output ?: "Unknown FFmpeg error"
                Log.w(TAG, "FFmpeg OGG export failed: $msg")
                throw IllegalStateException("OGG encode failed (check logcat)")
            }
            oggOutput
        }
    }
}
