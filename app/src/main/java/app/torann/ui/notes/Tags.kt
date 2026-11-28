package app.torann.ui.notes

/** Built-in quick tags for common noise sources. Ids are stored; labels are display-only. */
enum class QuickTag(val id: String, val emoji: String, val label: String) {
    CONSTRUCTION("construction", "🏗️", "Construction"),
    STREET("street", "🚦", "Street noise"),
    CARS("cars", "🚗", "Cars"),
    MOPEDS("mopeds", "🛵", "Mopeds & motorbikes"),
    TRUCKS("trucks", "🚚", "Trucks & buses"),
    PEOPLE("people", "🗣️", "People talking"),
    MUSIC("music", "🎵", "Music"),
    NEIGHBOURS("neighbours", "🏠", "Neighbours"),
    SIRENS("sirens", "🚨", "Sirens"),
    AIRCRAFT("aircraft", "✈️", "Aircraft"),
    TRAINS("trains", "🚆", "Trains & trams"),
    DOGS("dogs", "🐕", "Dogs"),
    MACHINERY("machinery", "⚙️", "Machinery & AC"),
    NATURE("nature", "🌿", "Wind, rain & nature");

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
