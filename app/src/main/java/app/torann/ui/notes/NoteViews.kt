package app.torann.ui.notes

import android.view.LayoutInflater
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import app.torann.R
import app.torann.data.Annotation
import app.torann.databinding.ItemNoteBinding
import app.torann.ui.NoiseLevel
import app.torann.ui.widget.LevelGlyphDrawable
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object NoteViews {

    /** Renders up to [limit] note rows; tapping a row calls [onClick]. */
    fun bindRows(container: LinearLayout, notes: List<Annotation>, limit: Int = 30, onClick: (Annotation) -> Unit) {
        val ctx = container.context
        val inflater = LayoutInflater.from(ctx)
        val fmt = SimpleDateFormat("EEE d MMM · HH:mm", Locale.getDefault())
        container.removeAllViews()
        notes.take(limit).forEach { n ->
            val row = ItemNoteBinding.inflate(inflater, container, false)
            val tags = n.tagList
            row.tvEmoji.text = tags.firstOrNull()?.let { QuickTag.emoji(it) } ?: "📝"
            row.tvPrimary.text = if (tags.isNotEmpty())
                tags.joinToString(", ") { QuickTag.display(it).substringAfter(' ') }
            else n.text.orEmpty()
            row.tvText.text = if (tags.isNotEmpty()) n.text.orEmpty() else ""
            row.tvText.isVisible = row.tvText.text.isNotEmpty()
            row.tvMeta.text = fmt.format(Date(n.timestamp)) +
                if (tags.size > 1) "  " + tags.drop(1).joinToString("") { QuickTag.emoji(it) } else ""
            val db = n.decibelLevel
            if (db != null) {
                val level = NoiseLevel.of(db)
                row.tvLevel.text = String.format(Locale.getDefault(), "%.0f", db)
                row.tvLevel.setTextColor(ContextCompat.getColor(ctx, level.color))
                row.tvLevel.setCompoundDrawablesRelative(LevelGlyphDrawable.forLevel(ctx, level, 14), null, null, null)
            } else {
                row.tvLevel.text = ""
            }
            row.root.setOnClickListener { onClick(n) }
            container.addView(row.root)
        }
    }

    /** Chips with counts of each tag across [notes], most frequent first. */
    fun bindTagSummary(group: ChipGroup, notes: List<Annotation>, max: Int = 8) {
        val inflater = LayoutInflater.from(group.context)
        group.removeAllViews()
        notes.flatMap { it.tagList }
            .groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }
            .take(max)
            .forEach { (tag, count) ->
                val chip = inflater.inflate(R.layout.chip_static, group, false) as Chip
                chip.text = "${QuickTag.display(tag)} ×$count"
                group.addView(chip)
            }
        group.isVisible = group.childCount > 0
    }
}
