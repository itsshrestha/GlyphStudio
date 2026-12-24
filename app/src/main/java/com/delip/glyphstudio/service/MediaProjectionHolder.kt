package com.delip.glyphstudio.service

import android.content.Intent

/**
 * Holds single-use MediaProjection consent data between MainActivity and LiveVisualizerService.
 */
object MediaProjectionHolder {
    @Volatile
    var resultCode: Int = 0

    @Volatile
    var resultData: Intent? = null

    fun consume(): Pair<Int, Intent>? {
        val data = resultData ?: return null
        val code = resultCode
        resultData = null
        resultCode = 0
        return code to data
    }

    fun hasConsent(): Boolean = resultData != null

    fun clear() {
        resultData = null
        resultCode = 0
    }
}
