package app.torann.ui

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.torann.R
import app.torann.data.TorannDatabase
import app.torann.data.MonitoringService
import app.torann.data.RangeStats
import app.torann.databinding.FragmentLiveBinding
import app.torann.ui.notes.NoteSheet
import app.torann.ui.share.ShareSessionSheet
import app.torann.ui.widget.LevelGlyphDrawable
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale

class LiveFragment : Fragment() {

    private var _binding: FragmentLiveBinding? = null
    private val binding get() = _binding!!

    private var listener: ServiceConnectionManager.Listener? = null
    private var monitoring = false
    private var todayStats: RangeStats? = null
    private var lastLevel: NoiseLevel? = null
    private var lastOfferedSession: Long? = null
    private var justStopped = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result[Manifest.permission.RECORD_AUDIO] == true) {
            startMonitoring()
        } else {
            snack(R.string.mic_permission_required)
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentLiveBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.content.applyInsetPadding(top = true, bottom = true)

        binding.tvGreeting.text = greeting()
        Bars.renderLegend(binding.zoneLegend, short = false, textColorRes = R.color.text_tertiary)
        renderMonitoring(false)

        binding.btnToggleMonitoring.setOnClickListener { onToggle() }
        binding.btnAddNote.setOnClickListener {
            if (childFragmentManager.findFragmentByTag(NoteSheet.TAG) == null)
                NoteSheet.newNote().show(childFragmentManager, NoteSheet.TAG)
        }
        binding.btnCalibrate.setOnClickListener {
            if (childFragmentManager.findFragmentByTag(CalibrationSheet.TAG) == null)
                CalibrationSheet().show(childFragmentManager, CalibrationSheet.TAG)
        }
        binding.btnResetPeak.setOnClickListener {
            ServiceConnectionManager.service?.resetPeak()
            binding.liveBars.clear()
            renderStats()
        }

        // Register once per view; LiveData observers follow the view lifecycle.
        val l = ServiceConnectionManager.Listener { svc -> observe(svc) }
        listener = l
        ServiceConnectionManager.addListener(l)

        // "Today so far" summary shown while idle.
        val dao = TorannDatabase.getInstance(requireContext()).noiseMeasurementDao()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                dao.getStatsSince(startOfToday()).collect { s ->
                    todayStats = s
                    if (!monitoring) renderStats()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        binding.waves.start()
    }

    override fun onPause() {
        binding.waves.stop()
        super.onPause()
    }

    private fun observe(svc: MonitoringService) {
        if (_binding == null) return
        svc.currentDecibel.observe(viewLifecycleOwner) { db -> onReading(svc, db) }
        svc.isMonitoring.observe(viewLifecycleOwner) { active -> renderMonitoring(active) }
        svc.finishedSession.observe(viewLifecycleOwner) { id -> onSessionFinished(id) }
        svc.clipping.observe(viewLifecycleOwner) { clip ->
            val b = _binding ?: return@observe
            if (!monitoring) return@observe
            if (clip) {
                b.tvLevelHint.setText(R.string.clipping)
                b.tvLevelHint.setTextColor(ContextCompat.getColor(requireContext(), R.color.level_extreme))
            } else {
                b.tvLevelHint.text = lastLevel?.hint.orEmpty()
                b.tvLevelHint.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_tertiary))
            }
        }
        svc.location.observe(viewLifecycleOwner) { loc ->
            binding.tvLocation.text = when {
                loc?.address != null -> loc.address
                !hasLocationPermission() -> getString(R.string.location_off)
                else -> getString(R.string.location_waiting)
            }
        }
    }

    /** After Stop: offer to share the session (once per session id). */
    private fun onSessionFinished(id: Long) {
        if (id == lastOfferedSession) return
        val first = lastOfferedSession == null
        lastOfferedSession = id
        if (first && !justStopped) return // stale value replayed when the view was (re)created
        justStopped = false
        val root = view ?: return
        com.google.android.material.snackbar.Snackbar.make(root, R.string.session_saved, 6000)
            .setAnchorView(requireActivity().findViewById(R.id.navCard))
            .setAction(R.string.share_button) {
                if (childFragmentManager.findFragmentByTag(ShareSessionSheet.TAG) == null)
                    ShareSessionSheet.forSession(id).show(childFragmentManager, ShareSessionSheet.TAG)
            }
            .setActionTextColor(ContextCompat.getColor(requireContext(), R.color.brand_sky))
            .show()
    }

    private fun onToggle() {
        val svc = ServiceConnectionManager.service
        if (svc?.isMonitoring?.value == true) {
            justStopped = true
            svc.stopMonitoring()
            return
        }
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startMonitoring()
        } else {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.RECORD_AUDIO,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    private fun startMonitoring() {
        val svc = ServiceConnectionManager.service
        if (svc == null) {
            ServiceConnectionManager.pendingStart = true
            snack(R.string.connecting, Snackbar.LENGTH_SHORT)
            return
        }
        binding.liveBars.clear()
        svc.startMonitoring()
    }

    private fun hasLocationPermission() =
        ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    // ------------------------------------------------------------ rendering

    private fun onReading(svc: MonitoringService, db: Float) {
        val b = _binding ?: return
        if (svc.isMonitoring.value != true) return
        val level = NoiseLevel.of(db)
        val color = ContextCompat.getColor(requireContext(), level.color)

        b.gauge.setValue(db)
        b.waves.setLevel(db, color)
        b.liveBars.push(db)
        b.tvCurrentDecibel.text = String.format(Locale.getDefault(), "%.0f", db)
        if (level != lastLevel) {
            lastLevel = level
            setLevelChip(level)
            if (svc.clipping.value != true) b.tvLevelHint.text = level.hint
        }
        renderStats()
    }

    private fun setLevelChip(level: NoiseLevel?) {
        val b = _binding ?: return
        val ctx = requireContext()
        if (level == null) {
            b.levelChip.visibility = View.INVISIBLE
            return
        }
        val color = ContextCompat.getColor(ctx, level.color)
        b.levelChip.visibility = View.VISIBLE
        b.levelChip.text = level.label
        b.levelChip.setTextColor(color)
        b.levelChip.backgroundTintList = ColorStateList.valueOf(ColorUtils.setAlphaComponent(color, 40))
        b.levelChip.setCompoundDrawablesRelative(LevelGlyphDrawable.forLevel(ctx, level, 14), null, null, null)
    }

    private fun fmt(v: Float?) = if (v == null || v.isNaN() || v <= 0f) getString(R.string.placeholder_value)
    else String.format(Locale.getDefault(), "%.0f", v)

    private fun colorStat(view: android.widget.TextView, v: Float?) {
        val c = if (v == null || v.isNaN() || v <= 0f) R.color.text_primary else NoiseLevel.of(v).color
        view.setTextColor(ContextCompat.getColor(requireContext(), c))
    }

    /** Session stats while recording; today's stored stats while idle. */
    private fun renderStats() {
        val b = _binding ?: return
        val svc = ServiceConnectionManager.service
        if (monitoring && svc != null) {
            b.tvStatsHeader.setText(R.string.stats_session)
            b.statMin.statLabel.setText(R.string.stat_min)
            b.statAvg.statLabel.text = getString(R.string.stat_avg_leq)
            b.statPeak.statLabel.setText(R.string.stat_peak)
            b.statMin.statValue.text = fmt(svc.sessionMin)
            b.statAvg.statValue.text = fmt(svc.sessionLeq)
            b.statPeak.statValue.text = fmt(svc.sessionPeak)
            colorStat(b.statMin.statValue, svc.sessionMin)
            colorStat(b.statAvg.statValue, svc.sessionLeq)
            colorStat(b.statPeak.statValue, svc.sessionPeak)
        } else {
            val s = todayStats
            b.tvStatsHeader.setText(R.string.stats_today)
            b.statMin.statLabel.setText(R.string.stat_avg)
            b.statAvg.statLabel.setText(R.string.stat_peak)
            b.statPeak.statLabel.setText(R.string.stat_readings)
            b.statMin.statValue.text = fmt(s?.avgDb)
            b.statAvg.statValue.text = fmt(s?.maxDb)
            b.statPeak.statValue.text =
                if (s != null && s.count > 0) s.count.toString() else getString(R.string.placeholder_value)
            colorStat(b.statMin.statValue, s?.avgDb)
            colorStat(b.statAvg.statValue, s?.maxDb)
            b.statPeak.statValue.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_primary))
        }
    }

    private fun renderMonitoring(active: Boolean) {
        val b = _binding ?: return
        val ctx = requireContext()
        monitoring = active
        b.gauge.active = active
        b.btnToggleMonitoring.apply {
            setText(if (active) R.string.stop_monitoring else R.string.start_monitoring)
            setIconResource(if (active) R.drawable.ic_stop else R.drawable.ic_play)
            val bg = if (active) R.color.surface_highest else R.color.brand_teal
            val fg = if (active) R.color.text_primary else R.color.on_brand
            backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(ctx, bg))
            setTextColor(ContextCompat.getColor(ctx, fg))
            iconTint = ColorStateList.valueOf(ContextCompat.getColor(ctx, fg))
        }
        b.tvStatus.setText(if (active) R.string.status_listening else R.string.status_idle)
        b.statusDot.backgroundTintList = ColorStateList.valueOf(
            ContextCompat.getColor(ctx, if (active) R.color.brand_teal else R.color.text_tertiary)
        )
        b.tvTraceSub.setText(if (active) R.string.live_trace_sub else R.string.trace_idle)
        if (!active) {
            lastLevel = null
            b.tvCurrentDecibel.setText(R.string.idle_value)
            b.tvCurrentDecibel.textSize = 44f
            b.tvUnit.visibility = View.GONE
            setLevelChip(null)
            b.tvLevelHint.setText(R.string.idle_hint)
            b.gauge.setValue(b.gauge.minDb)
            b.waves.setLevel(null, null)
        } else {
            b.tvCurrentDecibel.textSize = 80f
            b.tvUnit.visibility = View.VISIBLE
        }
        renderStats()
    }

    private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5..11 -> getString(R.string.greeting_morning)
        in 12..17 -> getString(R.string.greeting_afternoon)
        in 18..22 -> getString(R.string.greeting_evening)
        else -> getString(R.string.greeting_night)
    }

    private fun startOfToday(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    override fun onDestroyView() {
        listener?.let { ServiceConnectionManager.removeListener(it) }
        listener = null
        _binding = null
        super.onDestroyView()
    }
}
