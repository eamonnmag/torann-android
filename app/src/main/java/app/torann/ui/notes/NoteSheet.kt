package app.torann.ui.notes

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import app.torann.R
import app.torann.data.Annotation
import app.torann.data.TorannDatabase
import app.torann.data.Settings
import app.torann.databinding.SheetNoteBinding
import app.torann.ui.NoiseLevel
import app.torann.ui.ServiceConnectionManager
import app.torann.ui.applyInsetPadding
import app.torann.ui.widget.LevelGlyphDrawable
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.chip.Chip
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Bottom sheet for adding or editing a note: multi-select quick tags, user-defined
 * tags (persisted for reuse) and free text. New notes are stamped with the current
 * level and location from the monitoring service.
 */
class NoteSheet : BottomSheetDialogFragment() {

    private var _binding: SheetNoteBinding? = null
    private val binding get() = _binding!!

    private var editing: Annotation? = null
    private val selected = linkedSetOf<String>()

    // Snapshot for new notes
    private var timestamp = System.currentTimeMillis()
    private var level: Float? = null
    private var lat: Double? = null
    private var lng: Double? = null

    companion object {
        private const val ARG_ID = "id"
        const val TAG = "NoteSheet"
        fun newNote() = NoteSheet()
        fun edit(id: Long) = NoteSheet().apply { arguments = bundleOf(ARG_ID to id) }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = SheetNoteBinding.inflate(inflater, container, false)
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

        savedInstanceState?.getStringArrayList("sel")?.let { selected.addAll(it) }
        val id = arguments?.getLong(ARG_ID, -1L) ?: -1L
        if (id > 0) {
            viewLifecycleOwner.lifecycleScope.launch {
                val a = TorannDatabase.getInstance(requireContext()).annotationDao().get(id) ?: run {
                    dismiss(); return@launch
                }
                editing = a
                timestamp = a.timestamp; level = a.decibelLevel; lat = a.latitude; lng = a.longitude
                if (savedInstanceState == null) {
                    selected.addAll(a.tagList)
                    binding.etNote.setText(a.text.orEmpty())
                }
                binding.tvSheetTitle.setText(R.string.note_edit_title)
                binding.btnDelete.isVisible = true
                renderSnapshot()
                renderChips()
            }
        } else {
            val svc = ServiceConnectionManager.service
            level = svc?.latestLevel?.takeIf { !it.isNaN() }
            svc?.currentLocation()?.let { lat = it.latitude; lng = it.longitude }
            renderSnapshot()
            renderChips()
        }

        binding.newTagLayout.setEndIconOnClickListener { addCustomTag() }
        binding.etNewTag.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_DONE) { addCustomTag(); true } else false
        }
        binding.btnSave.setOnClickListener { save() }
        binding.btnDelete.setOnClickListener { delete() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList("sel", ArrayList(selected))
    }

    private fun renderSnapshot() {
        val ctx = requireContext()
        val time = SimpleDateFormat("EEE HH:mm", Locale.getDefault()).format(Date(timestamp))
        val l = level
        if (l != null) {
            val nl = NoiseLevel.of(l)
            binding.tvSnapshot.text = String.format(Locale.getDefault(), "%.0f dBA · %s · %s", l, nl.label, time)
            binding.tvSnapshot.setCompoundDrawablesRelative(LevelGlyphDrawable.forLevel(ctx, nl, 16), null, null, null)
        } else {
            binding.tvSnapshot.text = if (editing == null) getString(R.string.note_not_measuring) else time
            binding.tvSnapshot.setCompoundDrawablesRelative(null, null, null, null)
        }
    }

    private fun renderChips() {
        val ctx = requireContext()
        val group = binding.chipGroup
        group.removeAllViews()

        val inflater = LayoutInflater.from(ctx)
        fun chip(id: String, text: String, custom: Boolean) =
            (inflater.inflate(R.layout.chip_tag, group, false) as Chip).apply {
            this.text = text
            isCheckable = true
            isChecked = id in selected
            setOnCheckedChangeListener { _, checked -> if (checked) selected += id else selected -= id }
            if (custom) setOnLongClickListener {
                Settings.removeCustomTag(ctx, id.removePrefix(QuickTag.CUSTOM_PREFIX))
                selected -= id
                renderChips()
                true
            }
        }

        QuickTag.entries.forEach { group.addView(chip(it.id, "${it.emoji} ${it.label}", false)) }

        // saved custom tags, plus any custom tag on the note being edited
        val customs = (Settings.customTags(ctx).map { QuickTag.customId(it) } +
            selected.filter { it.startsWith(QuickTag.CUSTOM_PREFIX) }).distinct()
        customs.forEach { group.addView(chip(it, QuickTag.display(it), true)) }
        binding.tvCustomHint.isVisible = customs.isNotEmpty()

        // "+ New tag" action
        group.addView(Chip(ctx).apply {
            text = getString(R.string.note_new_tag)
            setChipIconResource(R.drawable.ic_add)
            chipIconTint = android.content.res.ColorStateList.valueOf(ctx.getColor(R.color.brand_sky))
            setTextColor(ctx.getColor(R.color.brand_sky))
            chipBackgroundColor = android.content.res.ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
            chipStrokeColor = android.content.res.ColorStateList.valueOf(ctx.getColor(R.color.brand_sky))
            chipStrokeWidth = resources.displayMetrics.density
            setOnClickListener {
                binding.newTagLayout.isVisible = true
                binding.etNewTag.requestFocus()
            }
        })
    }

    private fun addCustomTag() {
        val label = binding.etNewTag.text?.toString()?.trim().orEmpty()
        if (label.isEmpty()) return
        Settings.addCustomTag(requireContext(), label)
        val stored = Settings.customTags(requireContext()).firstOrNull { it.equals(label.replace(",", " "), true) }
            ?: label
        selected += QuickTag.customId(stored)
        binding.etNewTag.setText("")
        binding.newTagLayout.isVisible = false
        renderChips()
    }

    private fun save() {
        val text = binding.etNote.text?.toString()?.trim().orEmpty()
        if (selected.isEmpty() && text.isEmpty()) {
            Toast.makeText(requireContext(), R.string.note_need_content, Toast.LENGTH_SHORT).show()
            return
        }
        val note = Annotation(
            id = editing?.id ?: 0,
            timestamp = timestamp,
            tags = selected.joinToString(","),
            text = text.ifEmpty { null },
            decibelLevel = level,
            latitude = lat,
            longitude = lng
        )
        val appCtx = requireContext().applicationContext
        // Use the activity scope so the write isn't cancelled when the sheet closes.
        requireActivity().lifecycleScope.launch {
            TorannDatabase.getInstance(appCtx).annotationDao().upsert(note)
        }
        Toast.makeText(appCtx, R.string.note_saved, Toast.LENGTH_SHORT).show()
        dismiss()
    }

    private fun delete() {
        val a = editing ?: return
        val appCtx = requireContext().applicationContext
        requireActivity().lifecycleScope.launch {
            TorannDatabase.getInstance(appCtx).annotationDao().delete(a)
        }
        Toast.makeText(appCtx, R.string.note_deleted, Toast.LENGTH_SHORT).show()
        dismiss()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
