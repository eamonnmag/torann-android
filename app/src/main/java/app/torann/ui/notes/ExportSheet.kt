package app.torann.ui.notes

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import app.torann.R
import app.torann.data.Annotation
import app.torann.databinding.SheetExportBinding
import app.torann.export.NoteExporter
import app.torann.ui.applyInsetPadding
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.chip.Chip
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Export notes as CSV: choose period, all tags or one tag, and optional surrounding levels. */
class ExportSheet : BottomSheetDialogFragment() {

    private var _binding: SheetExportBinding? = null
    private val binding get() = _binding!!

    /** null = all tags */
    private var selectedTag: String? = null
    private var matching: List<Annotation> = emptyList()
    private var loadJob: Job? = null

    companion object { const val TAG = "ExportSheet" }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = SheetExportBinding.inflate(inflater, container, false)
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
        selectedTag = savedInstanceState?.getString("tag")
        binding.rangeToggle.addOnButtonCheckedListener { _, _, checked -> if (checked) reload() }
        binding.btnExport.setOnClickListener { export() }
        reload()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("tag", selectedTag)
    }

    private fun since(): Long {
        val now = System.currentTimeMillis()
        return when (binding.rangeToggle.checkedButtonId) {
            R.id.rangeWeek -> now - 7 * 86_400_000L
            R.id.rangeMonth -> now - 30 * 86_400_000L
            else -> 0L
        }
    }

    /** Loads notes in the period, rebuilds tag chips (with counts) and the match count. */
    private fun reload() {
        loadJob?.cancel()
        loadJob = viewLifecycleOwner.lifecycleScope.launch {
            val ctx = requireContext()
            val all = NoteExporter.filter(ctx, since(), null)
            val b = _binding ?: return@launch
            val counts = all.flatMap { it.tagList }.groupingBy { it }.eachCount()
                .entries.sortedByDescending { it.value }
            if (selectedTag != null && selectedTag !in counts.map { it.key }) selectedTag = null

            val inflater = LayoutInflater.from(ctx)
            b.tagChips.setOnCheckedStateChangeListener(null)
            b.tagChips.removeAllViews()
            fun add(id: String?, text: String) {
                val chip = inflater.inflate(R.layout.chip_tag, b.tagChips, false) as Chip
                chip.id = View.generateViewId()
                chip.text = text
                chip.tag = id
                chip.isCheckable = true
                b.tagChips.addView(chip)
                if (id == selectedTag) b.tagChips.check(chip.id)
            }
            add(null, getString(R.string.export_all_tags) + " · ${all.size}")
            counts.forEach { (id, n) -> add(id, "${QuickTag.display(id)} · $n") }
            b.tagChips.setOnCheckedStateChangeListener { group, ids ->
                selectedTag = ids.firstOrNull()?.let { group.findViewById<Chip>(it)?.tag as? String }
                updateCount(all)
            }
            updateCount(all)
        }
    }

    private fun updateCount(all: List<Annotation>) {
        val b = _binding ?: return
        matching = all.filter { selectedTag == null || selectedTag in it.tagList }
        b.tvCount.text = if (matching.isEmpty()) getString(R.string.export_none)
        else resources.getQuantityString(R.plurals.export_count, matching.size, matching.size)
        b.btnExport.isEnabled = matching.isNotEmpty()
    }

    private fun export() {
        val notes = matching
        if (notes.isEmpty()) return
        val includeWindow = binding.switchWindow.isChecked
        val tag = selectedTag
        binding.btnExport.isEnabled = false
        val activity = requireActivity()
        activity.lifecycleScope.launch {
            try {
                val uri = NoteExporter.export(activity, notes, includeWindow, tag)
                val subject = activity.getString(R.string.export_subject) +
                    (tag?.let { " — " + QuickTag.label(it) } ?: "")
                activity.startActivity(NoteExporter.shareIntent(uri, subject))
                if (isAdded) dismiss()
            } catch (e: Exception) {
                Log.e(TAG, "Export failed", e)
                Toast.makeText(activity, R.string.export_failed, Toast.LENGTH_LONG).show()
                _binding?.btnExport?.isEnabled = true
            }
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
