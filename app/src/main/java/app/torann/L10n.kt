package app.torann

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * App-wide access to localized strings for code without a Context at hand
 * (enums, Canvas renderers). Uses the application context, which follows the
 * current locale (including the per-app language set in system settings).
 */
object L10n {
    private lateinit var app: Context

    fun init(context: Context) { app = context.applicationContext }

    fun str(@StringRes id: Int, vararg args: Any): String =
        if (args.isEmpty()) app.getString(id) else app.getString(id, *args)

    fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String =
        app.resources.getQuantityString(id, count, *args)

    /** Date format from a skeleton such as "EEEdMMM", ordered for the current locale. */
    fun dateFormat(skeleton: String): SimpleDateFormat {
        val locale = Locale.getDefault()
        return SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton), locale)
    }
}
