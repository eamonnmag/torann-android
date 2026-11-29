package app.torann.ui.share

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.location.Geocoder
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import app.torann.R
import app.torann.data.Session
import app.torann.data.SessionTimeline
import app.torann.data.Settings
import app.torann.data.TimelinePoint
import app.torann.data.TorannDatabase
import app.torann.databinding.SheetShareBinding
import app.torann.ui.applyInsetPadding
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Preview, name and share (or save) a session as an image. */
class ShareSessionSheet : BottomSheetDialogFragment() {

    private var _binding: SheetShareBinding? = null
    private val binding get() = _binding!!

    private var session: Session? = null
    private var points: List<TimelinePoint> = emptyList()
    private var place: String? = null
    private var placeLoaded = false
    private var bitmap: Bitmap? = null
    private var renderJob: Job? = null

    companion object {
        const val TAG = "ShareSessionSheet"
        private const val ARG_ID = "id"
        fun forSession(id: Long) = ShareSessionSheet().apply { arguments = bundleOf(ARG_ID to id) }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = SheetShareBinding.inflate(inflater, container, false)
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
        binding.btnSave.isVisible = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        binding.btnShare.isEnabled = false
        binding.btnSave.isEnabled = false

        val id = requireArguments().getLong(ARG_ID)
        viewLifecycleOwner.lifecycleScope.launch {
            val db = TorannDatabase.getInstance(requireContext())
            val s = withContext(Dispatchers.IO) { db.sessionDao().get(id) } ?: run { dismiss(); return@launch }
            points = withContext(Dispatchers.IO) { db.noiseMeasurementDao().timeline(s.startTs, s.endTs ?: s.startTs) }
            session = s
            if (savedInstanceState == null) binding.etTitle.setText(s.title.orEmpty())
            binding.switchPlace.isEnabled = s.latitude != null
            if (s.latitude == null) binding.tvPlaceSub.setText(R.string.share_place_none)

            binding.etTitle.doAfterTextChanged { scheduleRender(debounce = true) }
            binding.formatToggle.addOnButtonCheckedListener { _, _, checked -> if (checked) scheduleRender() }
            binding.switchPlace.setOnCheckedChangeListener { _, _ -> scheduleRender() }
            scheduleRender()
        }
        binding.btnShare.setOnClickListener { share() }
        binding.btnSave.setOnClickListener { save() }
    }

    private fun format() =
        if (binding.formatToggle.checkedButtonId == R.id.fmtStory) CardFormat.STORY else CardFormat.POST

    private fun title(): String =
        binding.etTitle.text?.toString()?.trim().orEmpty().ifEmpty { getString(R.string.share_default_title) }

    private fun scheduleRender(debounce: Boolean = false) {
        val s = session ?: return
        renderJob?.cancel()
        renderJob = viewLifecycleOwner.lifecycleScope.launch {
            if (debounce) delay(300)
            binding.progress.isVisible = true
            val wantPlace = binding.switchPlace.isChecked
            if (wantPlace && !placeLoaded) {
                place = withContext(Dispatchers.IO) { lookupPlace(s) }
                placeLoaded = true
                if (place == null) binding.tvPlaceSub.setText(R.string.share_place_none)
            }
            // Prefer the stored 1-s timeline; older sessions fall back to the 5-s readings.
            val stored = s.timeline()
            val timeline = stored ?: SessionTimeline.fromReadings(points)
            val card = SessionCard(
                title = title(),
                start = s.startTs,
                end = s.endTs ?: s.startTs,
                leq = s.leq ?: 0f,
                // minimum of 1-s (or 5-s) averages; ignores start-up blips in older sessions
                min = timeline?.leq?.minOrNull() ?: s.minDb,
                peak = if (stored != null) stored.max.max() else (s.peakDb ?: 0f),
                timeline = timeline,
                place = if (wantPlace) place else null,
                calibrationOffset = Settings.calibrationOffset(requireContext())
            )
            val fmt = format()
            val ctx = requireContext()
            val bmp = withContext(Dispatchers.Default) { SessionCardRenderer(ctx).render(card, fmt) }
            bitmap = bmp
            binding.preview.setImageBitmap(bmp)
            binding.progress.isVisible = false
            binding.btnShare.isEnabled = true
            binding.btnSave.isEnabled = true
        }
    }

    /** Town / area name via the platform geocoder; never exact coordinates. */
    @Suppress("DEPRECATION")
    private fun lookupPlace(s: Session): String? {
        val lat = s.latitude ?: return null
        val lng = s.longitude ?: return null
        if (!Geocoder.isPresent()) return null
        return runCatching {
            Geocoder(requireContext(), Locale.getDefault()).getFromLocation(lat, lng, 1)?.firstOrNull()?.let {
                it.subLocality ?: it.locality ?: it.subAdminArea ?: it.adminArea
            }
        }.getOrNull()
    }

    private fun fileName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(session?.startTs ?: 0L))
        return "torann-$stamp-${if (format() == CardFormat.STORY) "story" else "post"}.png"
    }

    private fun persistTitle() {
        val s = session ?: return
        val t = binding.etTitle.text?.toString()?.trim()?.ifEmpty { null }
        if (t == s.title) return
        val updated = s.copy(title = t)
        session = updated
        val appCtx = requireContext().applicationContext
        requireActivity().lifecycleScope.launch(Dispatchers.IO) {
            TorannDatabase.getInstance(appCtx).sessionDao().update(updated)
        }
    }

    private fun share() {
        val bmp = bitmap ?: return
        persistTitle()
        val activity = requireActivity()
        activity.lifecycleScope.launch {
            try {
                val uri = withContext(Dispatchers.IO) {
                    val dir = File(activity.cacheDir, "exports").apply { mkdirs() }
                    val file = File(dir, fileName())
                    file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    FileProvider.getUriForFile(activity, activity.packageName + ".fileprovider", file)
                }
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_TEXT, activity.getString(R.string.share_text))
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                activity.startActivity(Intent.createChooser(send, activity.getString(R.string.share_title)))
            } catch (e: Exception) {
                Log.e(TAG, "share failed", e)
                Toast.makeText(activity, R.string.share_failed, Toast.LENGTH_LONG).show()
            }
        }
    }

    /** Saves to Pictures/Torann via MediaStore (Android 10+, no storage permission needed). */
    private fun save() {
        val bmp = bitmap ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        persistTitle()
        val activity = requireActivity()
        val name = fileName()
        activity.lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = activity.contentResolver
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, name)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Torann")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
                    resolver.openOutputStream(uri)!!.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    values.clear(); values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }.isSuccess
            }
            Toast.makeText(activity, if (ok) R.string.share_saved else R.string.share_failed, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroyView() {
        renderJob?.cancel()
        _binding = null
        super.onDestroyView()
    }
}
