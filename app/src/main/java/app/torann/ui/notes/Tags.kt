package app.torann.ui.notes

import androidx.annotation.StringRes
import app.torann.L10n
import app.torann.R

/** Built-in quick tags for common noise sources. Ids are stored; labels are display-only. */
enum class QuickTag(val id: String, val emoji: String, @StringRes private val labelRes: Int) {
    CONSTRUCTION("construction", "🏗️", R.string.tag_construction),
    STREET("street", "🚦", R.string.tag_street),
    CARS("cars", "🚗", R.string.tag_cars),
    MOPEDS("mopeds", "🛵", R.string.tag_mopeds),
    TRUCKS("trucks", "🚚", R.string.tag_trucks),
    PEOPLE("people", "🗣️", R.string.tag_people),
    MUSIC("music", "🎵", R.string.tag_music),
    NEIGHBOURS("neighbours", "🏠", R.string.tag_neighbours),
    SIRENS("sirens", "🚨", R.string.tag_sirens),
    AIRCRAFT("aircraft", "✈️", R.string.tag_aircraft),
    TRAINS("trains", "🚆", R.string.tag_trains),
    DOGS("dogs", "🐕", R.string.tag_dogs),
    MACHINERY("machinery", "⚙️", R.string.tag_machinery),
    NATURE("nature", "🌿", R.string.tag_nature);

    val label: String get() = L10n.str(labelRes)

    companion object {
        private val byId = entries.associateBy { it.id }
        const val CUSTOM_PREFIX = "custom:"

        fun customId(label: String) = CUSTOM_PREFIX + label

        /** Display text for a stored tag id. */
        fun display(id: String): String = byId[id]?.let { "${it.emoji} ${it.label}" }
            ?: if (id.startsWith(CUSTOM_PREFIX)) "🏷️ ${id.removePrefix(CUSTOM_PREFIX)}" else id

        /** Plain label without emoji (for exports). */
        fun label(id: String): String = byId[id]?.label ?: id.removePrefix(CUSTOM_PREFIX)

        fun emoji(id: String): String = byId[id]?.emoji ?: "🏷️"
    }
}
