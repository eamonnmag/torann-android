package app.torann.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import app.torann.R
import app.torann.data.MonitoringService
import app.torann.data.Settings
import app.torann.databinding.SheetCalibrationBinding
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import java.util.Locale

/** Lets the user match readings to a reference meter by adjusting a dB offset. */
class CalibrationSheet : BottomSheetDialogFragment() {

    private var _binding: SheetCalibrationBinding? = null
    private val binding get() = _binding!!
    private var listener: ServiceConnectionManager.Listener? = null

    companion object { const val TAG = "CalibrationSheet" }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = SheetCalibrationBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onStart() {
        super.onStart()
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            state = BottomSheetBehavior.STATE_EXPANDED
            skipCollapsed = true
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.sheetContent.applyInsetPadding(top = false, bottom = true)
        val ctx = requireContext()

        val initial = (ServiceConnectionManager.service?.calibrationOffset ?: Settings.calibrationOffset(ctx))
            .coerceIn(-30f, 30f)
        binding.slider.value = (Math.round(initial * 2) / 2f)
        renderOffset(binding.slider.value)

        binding.slider.addOnChangeListener { _, value, _ -> apply(value) }
        binding.btnReset.setOnClickListener { binding.slider.value = 0f }

        val l = ServiceConnectionManager.Listener { svc -> observe(svc) }
        listener = l
        ServiceConnectionManager.addListener(l)
        renderInfo(ServiceConnectionManager.service)
    }

    private fun apply(value: Float) {
        val svc = ServiceConnectionManager.service
        if (svc != null) svc.setCalibrationOffset(value) else Settings.setCalibrationOffset(requireContext(), value)
        renderOffset(value)
        renderInfo(svc)
    }

    private fun observe(svc: MonitoringService) {
        if (_binding == null) return
        svc.currentDecibel.observe(viewLifecycleOwner) { db ->
            if (svc.isMonitoring.value == true) {
                binding.tvLive.text = String.format(Locale.getDefault(), "%.1f", db)
            }
        }
        svc.isMonitoring.observe(viewLifecycleOwner) { active ->
            binding.tvLiveHint.isVisible = !active
            if (!active) binding.tvLive.setText(R.string.placeholder_value)
            renderInfo(svc)
        }
    }

    private fun renderOffset(v: Float) {
        binding.tvOffset.text = getString(R.string.calib_offset, v)
    }

    private fun renderInfo(svc: MonitoringService?) {
        val b = _binding ?: return
        val active = svc?.isMonitoring?.value == true && svc.sampleRate > 0
        b.tvSource.isVisible = active
        b.tvCeiling.isVisible = active
        if (active && svc != null) {
            b.tvSource.text = getString(R.string.calib_source, svc.audioSourceLabel, svc.sampleRate)
            b.tvCeiling.text = getString(R.string.calib_ceiling, svc.maxMeasurableDb)
        }
    }

    override fun onDestroyView() {
        listener?.let { ServiceConnectionManager.removeListener(it) }
        listener = null
        _binding = null
        super.onDestroyView()
    }
}
