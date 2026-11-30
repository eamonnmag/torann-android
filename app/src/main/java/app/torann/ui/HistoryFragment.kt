package app.torann.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.torann.R
import app.torann.data.BucketCount
import app.torann.data.TorannDatabase
import app.torann.data.HourAvg
import app.torann.data.RangeStats
import app.torann.databinding.FragmentHistoryBinding
import app.torann.ui.notes.ExportSheet
import app.torann.ui.share.ShareSessionSheet
import app.torann.ui.notes.NoteSheet
import app.torann.ui.notes.NoteViews
import app.torann.ui.notes.QuickTag
import app.torann.ui.widget.LevelGlyphDrawable
import app.torann.ui.widget.RangeChartView
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HistoryFragment : Fragment() {

    private var _binding: FragmentHistoryBinding? = null
    private val binding get() = _binding!!

    private enum class Range(
        val hours: Int, val bucketMinutes: Int, val subtitle: Int,
        val axisPattern: String, val tipPattern: String
    ) {
        TODAY(24, 15, R.string.chart_sub_today, "HH:mm", "HH:mm"),
        WEEK(24 * 7, 120, R.string.chart_sub_week, "EEE", "EEE HH:mm"),
        MONTH(24 * 30, 360, R.string.chart_sub_month, "d MMM", "d MMM HH:mm");

        fun since(now: Long = System.currentTimeMillis()) = now - hours * 3_600_000L
    }

    private val range = MutableStateFlow(Range.WEEK)
    private var lastChartRange: Range? = null
    private var lastRhythmRange: Range? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHistoryBinding.inflate(inflater, container, false)
        return binding.root
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.content.applyInsetPadding(top = true, bottom = true)

        binding.statMin.statLabel.setText(R.string.stat_quietest)
        binding.statPeak.statLabel.setText(R.string.stat_loudest)
        binding.statCount.statLabel.setText(R.string.stat_readings)

        binding.btnExport.setOnClickListener {
            if (childFragmentManager.findFragmentByTag(ExportSheet.TAG) == null)
                ExportSheet().show(childFragmentManager, ExportSheet.TAG)
        }

        binding.rangeToggle.addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            range.value = when (id) {
                R.id.chipToday -> Range.TODAY
                R.id.chipMonth -> Range.MONTH
                else -> Range.WEEK
            }
        }

        val db = TorannDatabase.getInstance(requireContext())
        val dao = db.noiseMeasurementDao()
        val notesDao = db.annotationDao()
        val sessionDao = db.sessionDao()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    range.flatMapLatest { r ->
                        _binding?.rangeSubtitle?.setText(r.subtitle)
                        val since = r.since()
                        dao.getBucketedSince(since, r.bucketMinutes * 60_000L)
                    }.collect { renderChart(it, range.value) }
                }
                launch {
                    range.flatMapLatest { notesDao.since(it.since()) }.collect { notes -> renderNotes(notes) }
                }
                launch {
                    range.flatMapLatest { sessionDao.recent(it.since(), 15) }.collect { renderSessions(it) }
                }
                launch {
                    range.flatMapLatest { r ->
                        val since = r.since()
                        combine(
                            dao.getStatsSince(since),
                            dao.getBucketCountsSince(since),
                            dao.getHourOfDaySince(since)
                        ) { s, z, h -> Triple(s, z, h) }
                    }.collect { (stats, zones, hours) ->
                        renderStats(stats)
                        renderInsight(stats, zones, hours)
                        _binding?.let { Bars.renderZones(it.zoneRows, zones) }
                        renderRhythm(hours, range.value)
                    }
                }
            }
        }
    }

    private fun renderSessions(sessions: List<app.torann.data.Session>) {
        val b = _binding ?: return
        val ctx = requireContext()
        b.tvSessionsEmpty.visibility = if (sessions.isEmpty()) View.VISIBLE else View.GONE
        b.sessionRows.removeAllViews()
        val dateFmt = app.torann.L10n.dateFormat("EEEdMMMHHmm")
        sessions.forEach { s ->
            val row = app.torann.databinding.ItemSessionBinding.inflate(layoutInflater, b.sessionRows, false)
            val peak = s.peakDb ?: 0f
            val level = NoiseLevel.of(peak)
            row.ivGlyph.setImageDrawable(LevelGlyphDrawable.forLevel(ctx, level, 20))
            row.tvTitle.text = s.title ?: dateFmt.format(Date(s.startTs))
            row.tvMeta.text = buildString {
                if (s.title != null) append(dateFmt.format(Date(s.startTs))).append(" · ")
                append(app.torann.ui.share.Exposure.formatDuration(s.durationMs / 3_600_000.0, getString(R.string.duration_over_24h)))
                s.leq?.let { append(" · ").append(getString(R.string.session_avg, it)) }
                append(" · ").append(getString(R.string.session_peak, peak))
            }
            val open = View.OnClickListener {
                if (childFragmentManager.findFragmentByTag(ShareSessionSheet.TAG) == null)
                    ShareSessionSheet.forSession(s.id).show(childFragmentManager, ShareSessionSheet.TAG)
            }
            row.root.setOnClickListener(open)
            row.btnShare.setOnClickListener(open)
            b.sessionRows.addView(row.root)
        }
    }

    private fun renderNotes(notes: List<app.torann.data.Annotation>) {
        val b = _binding ?: return
        b.tvNotesEmpty.visibility = if (notes.isEmpty()) View.VISIBLE else View.GONE
        NoteViews.bindTagSummary(b.noteTagSummary, notes)
        NoteViews.bindRows(b.noteRows, notes) { n ->
            if (childFragmentManager.findFragmentByTag(NoteSheet.TAG) == null)
                NoteSheet.edit(n.id).show(childFragmentManager, NoteSheet.TAG)
        }
        b.rangeChart.notes = notes.map { n ->
            n.timestamp to (n.tagList.firstOrNull()?.let { QuickTag.emoji(it) } ?: "📝")
        }
    }

    private fun fmt(v: Float?) =
        v?.let { String.format(Locale.getDefault(), "%.0f", it) } ?: getString(R.string.placeholder_value)

    private fun renderStats(s: RangeStats) {
        val b = _binding ?: return
        val ctx = requireContext()
        b.heroValue.text = fmt(s.avgDb)
        b.statMin.statValue.text = fmt(s.minDb)
        b.statPeak.statValue.text = fmt(s.maxDb)
        b.statCount.statValue.text = if (s.count > 0) s.count.toString() else getString(R.string.placeholder_value)
        s.minDb?.let { b.statMin.statValue.setTextColor(ContextCompat.getColor(ctx, NoiseLevel.of(it).color)) }
        s.maxDb?.let { b.statPeak.statValue.setTextColor(ContextCompat.getColor(ctx, NoiseLevel.of(it).color)) }

        val avg = s.avgDb
        if (avg == null) {
            b.heroChip.visibility = View.INVISIBLE
        } else {
            val level = NoiseLevel.of(avg)
            b.heroChip.visibility = View.VISIBLE
            b.heroChip.text = level.label
            b.heroChip.setTextColor(ContextCompat.getColor(ctx, level.color))
            b.heroChip.setCompoundDrawablesRelative(LevelGlyphDrawable.forLevel(ctx, level, 14), null, null, null)
        }
    }

    /** One plain-language sentence derived from the data in range. */
    private fun renderInsight(s: RangeStats, zones: List<BucketCount>, hours: List<HourAvg>) {
        val b = _binding ?: return
        if (s.count == 0) {
            b.heroInsight.setText(R.string.insight_none)
            return
        }
        val parts = mutableListOf<String>()
        hours.maxByOrNull { it.avgDb }?.let {
            parts += getString(R.string.insight_loudest_hour, String.format(Locale.getDefault(), "%02d:00", it.hour))
        }
        val total = zones.sumOf { it.count }
        if (total > 0) {
            val loud = zones.filter { it.bucket == "loud" || it.bucket == "extreme" }.sumOf { it.count }
            parts += getString(R.string.insight_loud_share, 100f * loud / total)
        }
        b.heroInsight.text = parts.joinToString(" · ")
    }

    private fun renderChart(buckets: List<app.torann.data.TimeBucket>, r: Range) {
        val b = _binding ?: return
        b.tvEmpty.visibility = if (buckets.isEmpty()) View.VISIBLE else View.GONE
        val axis = SimpleDateFormat(r.axisPattern, Locale.getDefault())
        val tip = SimpleDateFormat(r.tipPattern, Locale.getDefault())
        val bucketMs = r.bucketMinutes * 60_000L
        b.rangeChart.labelFormatter = { axis.format(Date(it)) }
        b.rangeChart.tooltipTimeFormatter = { t ->
            tip.format(Date(t)) + " – " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(t + bucketMs))
        }
        b.rangeChart.maxGapMs = bucketMs * 3 / 2
        b.rangeChart.bucketMs = bucketMs
        val now = System.currentTimeMillis()
        b.rangeChart.setData(
            // centre each point within its bucket
            buckets.map { RangeChartView.Point(it.bucketStart + bucketMs / 2, it.minDb, it.avgDb, it.maxDb, it.count) },
            r.since(now), now,
            animate = lastChartRange != r
        )
        lastChartRange = r
    }

    private fun renderRhythm(hours: List<HourAvg>, r: Range) {
        val b = _binding ?: return
        b.hourRadial.setData(hours.associate { it.hour to it.avgDb }, animate = lastRhythmRange != r)
        lastRhythmRange = r
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
