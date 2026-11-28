package app.torann.data

import android.content.Context
import androidx.core.content.edit

/** Small persisted preferences: calibration offset and user-defined tags. */
object Settings {
    private const val PREFS = "torann_settings"
    private const val KEY_OFFSET = "calibration_offset_db"
    private const val KEY_CUSTOM_TAGS = "custom_tags"

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** User calibration added on top of the built-in offset, in dB. */
    fun calibrationOffset(ctx: Context): Float = prefs(ctx).getFloat(KEY_OFFSET, 0f)
    fun setCalibrationOffset(ctx: Context, v: Float) = prefs(ctx).edit { putFloat(KEY_OFFSET, v) }

    fun customTags(ctx: Context): List<String> =
        prefs(ctx).getString(KEY_CUSTOM_TAGS, "")!!.split('\n').filter { it.isNotBlank() }

    fun addCustomTag(ctx: Context, label: String) {
        val clean = label.trim().replace(",", " ").replace("\n", " ").take(32)
        if (clean.isEmpty()) return
        val cur = customTags(ctx)
        if (cur.any { it.equals(clean, ignoreCase = true) }) return
        prefs(ctx).edit { putString(KEY_CUSTOM_TAGS, (cur + clean).joinToString("\n")) }
    }

    fun removeCustomTag(ctx: Context, label: String) {
        prefs(ctx).edit { putString(KEY_CUSTOM_TAGS, customTags(ctx).filterNot { it == label }.joinToString("\n")) }
    }
}
