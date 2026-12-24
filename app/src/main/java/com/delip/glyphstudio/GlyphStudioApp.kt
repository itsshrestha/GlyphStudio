package com.delip.glyphstudio

import android.app.Application
import com.delip.glyphstudio.data.LibraryRepository
import com.delip.glyphstudio.data.SettingsRepository
import com.delip.glyphstudio.glyph.GlyphHardwareController
import com.delip.glyphstudio.glyph.GlyphQuickController

class GlyphStudioApp : Application() {
    lateinit var settings: SettingsRepository
        private set
    lateinit var library: LibraryRepository
        private set
    lateinit var glyph: GlyphHardwareController
        private set
    lateinit var quick: GlyphQuickController
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = SettingsRepository(this)
        library = LibraryRepository(this)
        glyph = GlyphHardwareController(this)
        quick = GlyphQuickController(this)
        glyph.connect()
    }

    override fun onTerminate() {
        glyph.release()
        super.onTerminate()
    }

    companion object {
        @Volatile
        lateinit var instance: GlyphStudioApp
            private set
    }
}
