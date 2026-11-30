package app.torann.ui

import android.os.Bundle
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.TextViewCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import app.torann.R
import app.torann.data.TorannDatabase
import app.torann.data.LocationCluster
import app.torann.data.PeriodStats
import app.torann.databinding.FragmentMapBinding
import app.torann.ui.notes.NoteSheet
import app.torann.ui.notes.NoteViews
import app.torann.ui.widget.LevelGlyphDrawable
import app.torann.ui.widget.PinFactory
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.HeatmapLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import java.util.Locale

class MapFragment : Fragment() {

    private var _binding: FragmentMapBinding? = null
    private val binding get() = _binding!!
    private var map: MapLibreMap? = null
    private var clusters: List<LocationCluster> = emptyList()
    private var selectedIndex = -1

    companion object {
        private const val TAG = "MapFragment"

        /**
         * OpenFreeMap hosts the Fiord style with keyless tiles, glyphs and sprites.
         * The previous approach downloaded the upstream fiord JSON (which points at
         * MapTiler and needs an API key) and string-patched URLs at runtime, which
         * left tile/glyph sources broken.
         */
        private const val STYLE_URL = "https://tiles.openfreemap.org/styles/fiord"

        private const val SOURCE_ID = "noise-pins"
        private const val LAYER_HEAT = "noise-heat"
        private const val LAYER_PINS = "noise-pins-symbols"
    }

    private val mapView: MapView get() = binding.mapView

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentMapBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.mapHeader.applyTopInsetPadding()
        binding.mapProgress.applyTopInsetMargin()
        binding.btnRecenter.applyBottomInsetMargin()
        binding.locationDetailCard.applyBottomInsetMargin()
        Bars.renderLegend(binding.mapLegend, short = true)

        binding.btnCloseDetail.setOnClickListener { hideDetail() }
        binding.btnRecenter.setOnClickListener { frameClusters(animate = true) }
        binding.spotAvg.statLabel.text = getString(R.string.stat_avg)
        binding.spotRange.statLabel.setText(R.string.db_range_label)

        mapView.onCreate(savedInstanceState)
        mapView.addOnDidFailLoadingMapListener { msg ->
            Log.w(TAG, "Map failed to load: $msg")
            val b = _binding ?: return@addOnDidFailLoadingMapListener
            b.mapProgress.visibility = View.GONE
            snack(R.string.map_style_error)
        }
        mapView.getMapAsync { m -> onMapReady(m) }
    }

    private fun onMapReady(m: MapLibreMap) {
        map = m
        m.uiSettings.apply {
            isRotateGesturesEnabled = false
            isTiltGesturesEnabled = false
            val dp = resources.displayMetrics.density
            val navInset = androidx.core.view.ViewCompat.getRootWindowInsets(binding.root)
                ?.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())?.bottom ?: 0
            val bottom = resources.getDimensionPixelSize(R.dimen.nav_overlay_space) + navInset - (24 * dp).toInt()
            setAttributionMargins((8 * dp).toInt(), 0, (72 * dp).toInt(), bottom)
            setLogoMargins((12 * dp).toInt(), 0, 0, bottom)
        }
        m.setStyle(Style.Builder().fromUri(STYLE_URL)) { style ->
            val b = _binding ?: return@setStyle
            b.mapProgress.visibility = View.GONE
            addNoiseLayers(style)
            loadClusters()
        }
        m.addOnMapClickListener { point ->
            val screen = m.projection.toScreenLocation(point)
            val id = m.queryRenderedFeatures(screen, LAYER_PINS)
                .firstOrNull()?.getStringProperty("id")
            val cluster = clusters.firstOrNull { key(it) == id }
            if (cluster != null) showLocationDetail(cluster) else hideDetail()
            cluster != null
        }
    }

    private fun key(c: LocationCluster) = "${c.lat},${c.lng}"

    private fun addNoiseLayers(style: Style) {
        val ctx = requireContext()
        fun c(res: Int) = ContextCompat.getColor(ctx, res)
        style.addSource(GeoJsonSource(SOURCE_ID, FeatureCollection.fromFeatures(emptyList())))

        // Soft heat glow under the pins: weight grows with the spot's average level.
        style.addLayer(HeatmapLayer(LAYER_HEAT, SOURCE_ID).withProperties(
            PropertyFactory.heatmapWeight(Expression.interpolate(
                Expression.linear(), Expression.get("avg"),
                Expression.stop(30, 0.1f), Expression.stop(95, 1f)
            )),
            PropertyFactory.heatmapIntensity(Expression.interpolate(
                Expression.linear(), Expression.zoom(),
                Expression.stop(8, 0.8f), Expression.stop(16, 1.6f)
            )),
            PropertyFactory.heatmapRadius(Expression.interpolate(
                Expression.linear(), Expression.zoom(),
                Expression.stop(8, 18f), Expression.stop(16, 70f)
            )),
            PropertyFactory.heatmapColor(Expression.interpolate(
                Expression.linear(), Expression.heatmapDensity(),
                Expression.stop(0, Expression.rgba(0, 0, 0, 0)),
                Expression.stop(0.15, Expression.color(c(R.color.level_quiet))),
                Expression.stop(0.4, Expression.color(c(R.color.level_moderate))),
                Expression.stop(0.65, Expression.color(c(R.color.level_busy))),
                Expression.stop(0.85, Expression.color(c(R.color.level_loud))),
                Expression.stop(1, Expression.color(c(R.color.level_extreme)))
            )),
            PropertyFactory.heatmapOpacity(0.45f)
        ))

        // Pin badges (glyph + dB), louder spots drawn on top.
        style.addLayer(SymbolLayer(LAYER_PINS, SOURCE_ID).withProperties(
            PropertyFactory.iconImage(Expression.get("icon")),
            PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
            // Collision on: overlapping pins hide behind the louder one (lower sort
            // key = placed first) and reappear as you zoom in.
            PropertyFactory.iconAllowOverlap(false),
            PropertyFactory.iconIgnorePlacement(false),
            PropertyFactory.iconPadding(2f),
            PropertyFactory.symbolSortKey(Expression.product(Expression.literal(-1), Expression.get("avg")))
        ))
    }

    private fun iconName(i: Int) = "pin-$i"

    private fun setSelected(index: Int) {
        val style = map?.style ?: return
        val ctx = requireContext()
        if (selectedIndex in clusters.indices) {
            style.addImage(iconName(selectedIndex), PinFactory.create(ctx, clusters[selectedIndex].avgDb))
        }
        selectedIndex = index
        if (index in clusters.indices) {
            style.addImage(iconName(index), PinFactory.create(ctx, clusters[index].avgDb, selected = true))
        }
    }

    private fun loadClusters() {
        viewLifecycleOwner.lifecycleScope.launch {
            val dao = TorannDatabase.getInstance(requireContext()).noiseMeasurementDao()
            val result = withContext(Dispatchers.IO) { dao.getLocationClusters() }
            val b = _binding ?: return@launch
            clusters = result
            b.tvMapHint.setText(if (result.isEmpty()) R.string.map_hint_empty else R.string.map_hint_tap)

            val ctx = requireContext()
            val style = map?.style ?: return@launch
            selectedIndex = -1
            val features = result.mapIndexed { i, c ->
                style.addImage(iconName(i), PinFactory.create(ctx, c.avgDb))
                Feature.fromGeometry(Point.fromLngLat(c.lng, c.lat)).apply {
                    addStringProperty("id", key(c))
                    addStringProperty("icon", iconName(i))
                    addNumberProperty("avg", c.avgDb)
                    addNumberProperty("count", c.count)
                }
            }
            style.getSourceAs<GeoJsonSource>(SOURCE_ID)
                ?.setGeoJson(FeatureCollection.fromFeatures(features))
            frameClusters(animate = false)
        }
    }

    private fun frameClusters(animate: Boolean) {
        val m = map ?: return
        val pad = (72 * resources.displayMetrics.density).toInt()
        val update = when {
            // extra left padding for the navigation rail on large screens (0 on phones)
            clusters.size > 1 -> CameraUpdateFactory.newLatLngBounds(
                LatLngBounds.Builder().includes(clusters.map { LatLng(it.lat, it.lng) }).build(),
                pad + resources.getDimensionPixelSize(R.dimen.rail_space), pad, pad, pad
            )
            clusters.size == 1 -> CameraUpdateFactory.newLatLngZoom(
                LatLng(clusters[0].lat, clusters[0].lng), 14.0
            )
            else -> {
                val loc = ServiceConnectionManager.service?.location?.value
                val lat = loc?.latitude
                val lng = loc?.longitude
                if (lat != null && lng != null) CameraUpdateFactory.newLatLngZoom(LatLng(lat, lng), 14.0)
                else return
            }
        }
        if (animate) m.animateCamera(update, 600) else m.moveCamera(update)
    }

    // ---------------------------------------------------------------- detail card

    private fun dp(v: Int) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics
    ).toInt()

    /**
     * Moves the camera so the tapped spot sits in the part of the map that the
     * detail card/panel doesn't cover (above the bottom card, or left of the side panel).
     */
    private fun revealSpot(cluster: LocationCluster, bottomCard: Boolean) {
        val m = map ?: return
        val b = _binding ?: return
        val card = b.locationDetailCard
        val lp = card.layoutParams as ViewGroup.MarginLayoutParams
        val rail = resources.getDimensionPixelSize(R.dimen.rail_space).toDouble()
        val top = b.mapHeader.bottom.toDouble() // keep the spot clear of the floating header
        val padding = if (bottomCard) doubleArrayOf(rail, top, 0.0, (card.height + lp.bottomMargin).toDouble())
        else doubleArrayOf(rail, top, (card.width + lp.marginEnd).toDouble(), 0.0)
        m.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                org.maplibre.android.camera.CameraPosition.Builder(m.cameraPosition)
                    .target(LatLng(cluster.lat, cluster.lng))
                    .padding(padding)
                    .build()
            ), 450
        )
    }

    private fun hideDetail() {
        map?.let { m ->
            if (m.cameraPosition.padding?.any { it != 0.0 } == true) {
                m.animateCamera(CameraUpdateFactory.newCameraPosition(
                    org.maplibre.android.camera.CameraPosition.Builder(m.cameraPosition)
                        .padding(0.0, 0.0, 0.0, 0.0).build()), 300)
            }
        }
        setSelected(-1)
        _binding?.locationDetailCard?.visibility = View.GONE
        _binding?.btnRecenter?.visibility = View.VISIBLE
    }

    private fun showLocationDetail(cluster: LocationCluster) {
        setSelected(clusters.indexOf(cluster))
        viewLifecycleOwner.lifecycleScope.launch {
            val dao = TorannDatabase.getInstance(requireContext()).noiseMeasurementDao()
            val notesDao = TorannDatabase.getInstance(requireContext()).annotationDao()
            val (periods, buckets) = withContext(Dispatchers.IO) {
                dao.getPeriodsByLocation(cluster.lat, cluster.lng) to
                    dao.getBucketCounts(cluster.lat, cluster.lng)
            }
            val notes = withContext(Dispatchers.IO) { notesDao.atLocation(cluster.lat, cluster.lng) }
            val b = _binding ?: return@launch
            val ctx = requireContext()

            val level = NoiseLevel.of(cluster.avgDb)
            b.tvLocationTitle.text = getString(R.string.spot_title_level, level.label)
            b.tvLocationTitle.setCompoundDrawablesRelative(
                LevelGlyphDrawable.forLevel(ctx, level, 20), null, null, null
            )
            b.tvLocationTitle.compoundDrawablePadding = dp(10)
            b.tvLocationCoords.text = String.format(Locale.getDefault(), "%.3f, %.3f · ", cluster.lat, cluster.lng) +
                resources.getQuantityString(R.plurals.readings_count, cluster.count, cluster.count)
            b.spotAvg.statValue.text = String.format(Locale.getDefault(), "%.0f dB", cluster.avgDb)
            b.spotAvg.statValue.setTextColor(ContextCompat.getColor(ctx, NoiseLevel.of(cluster.avgDb).color))
            b.spotRange.statValue.text = String.format(
                Locale.getDefault(), "%.0f – %.0f", cluster.minDb, cluster.maxDb
            )

            b.heardSection.visibility = if (notes.isEmpty()) View.GONE else View.VISIBLE
            NoteViews.bindTagSummary(b.heardChips, notes, max = 6)
            NoteViews.bindRows(b.heardRows, notes, limit = 3) { n ->
                if (childFragmentManager.findFragmentByTag(NoteSheet.TAG) == null)
                    NoteSheet.edit(n.id).show(childFragmentManager, NoteSheet.TAG)
            }

            renderNightDay(periods)
            Bars.renderZones(b.bucketRows, buckets)

            // Cap the card so the map (and the tapped pin) stays visible; content scrolls inside.
            val card = b.locationDetailCard
            // Phones: a bottom card, capped so the map stays visible. Wide screens use a
            // full-height side panel (layout-w840dp), which is left as laid out.
            val bottomCard = card.layoutParams.width == ViewGroup.LayoutParams.MATCH_PARENT
            if (bottomCard) card.layoutParams = card.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
            card.visibility = View.VISIBLE
            card.post {
                if (bottomCard) {
                    val max = (b.root.height * 0.58f).toInt()
                    if (card.height > max) card.layoutParams = card.layoutParams.apply { height = max }
                }
                card.post { revealSpot(cluster, bottomCard) }
            }
            b.btnRecenter.visibility = View.GONE
        }
    }

    /**
     * Day / evening / night: share of readings (segmented bar), then one row per
     * period with its average and min–max range on a common dB scale, plus a
     * one-line day-vs-night comparison.
     */
    private fun renderNightDay(periods: List<PeriodStats>) {
        val ctx = requireContext()
        val container = binding.nightDayRow
        container.removeAllViews()

        data class Part(val key: String, val label: String, val hours: String, val color: Int)
        val parts = listOf(
            Part("day", getString(R.string.period_day), "06–18", ContextCompat.getColor(ctx, R.color.period_day)),
            Part("evening", getString(R.string.period_evening), "18–23", ContextCompat.getColor(ctx, R.color.period_evening)),
            Part("night", getString(R.string.period_night), "23–06", ContextCompat.getColor(ctx, R.color.period_night))
        )
        val byKey = periods.associateBy { it.period }
        val total = periods.sumOf { it.count }

        // share of readings
        container.addView(
            Bars.weightedBar(ctx, parts.map { (byKey[it.key]?.count ?: 0) to it.color }, total, dp(8)).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(8))
                    .apply { bottomMargin = dp(12) }
            }
        )

        parts.forEach { part ->
            val st = byKey[part.key]
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(12) }
                alpha = if (st == null) 0.45f else 1f
            }
            // label + hours + share
            row.addView(TextView(ctx).apply {
                val share = if (st != null && total > 0) String.format(Locale.getDefault(), " · %.0f%%", 100f * st.count / total) else ""
                text = "● ${part.label}\n${part.hours}$share"
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelMedium)
                setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                val sp = android.text.SpannableString(text)
                sp.setSpan(android.text.style.ForegroundColorSpan(part.color), 0, 1, 0)
                sp.setSpan(android.text.style.ForegroundColorSpan(ContextCompat.getColor(ctx, R.color.text_primary)),
                    2, 2 + part.label.length, 0)
                text = sp
                layoutParams = LinearLayout.LayoutParams(dp(96), LinearLayout.LayoutParams.WRAP_CONTENT)
            })
            // range strip
            row.addView(app.torann.ui.widget.RangeStripView(ctx).apply {
                if (st != null) set(st.minDb, st.avgDb, st.maxDb, ContextCompat.getColor(ctx, NoiseLevel.of(st.avgDb).color))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginEnd = dp(12) }
            })
            // average + range
            row.addView(TextView(ctx).apply {
                text = if (st == null) getString(R.string.no_data) else String.format(
                    Locale.getDefault(), "%.0f dB\n%.0f–%.0f", st.avgDb, st.minDb, st.maxDb
                )
                gravity = Gravity.END
                TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_LabelMedium)
                setTextColor(ContextCompat.getColor(ctx, R.color.text_tertiary))
                if (st != null) {
                    val sp = android.text.SpannableString(text)
                    val end = text.indexOf('\n')
                    sp.setSpan(android.text.style.ForegroundColorSpan(ContextCompat.getColor(ctx, NoiseLevel.of(st.avgDb).color)), 0, end, 0)
                    sp.setSpan(android.text.style.RelativeSizeSpan(1.25f), 0, end, 0)
                    text = sp
                }
                layoutParams = LinearLayout.LayoutParams(dp(64), LinearLayout.LayoutParams.WRAP_CONTENT)
            })
            container.addView(row)
        }

        // scale caption + comparison
        val day = byKey["day"]; val night = byKey["night"]
        val compare = if (day != null && night != null) {
            val diff = day.avgDb - night.avgDb
            when {
                diff >= 1f -> getString(R.string.nights_quieter, diff)
                diff <= -1f -> getString(R.string.nights_louder, -diff)
                else -> getString(R.string.nights_same)
            }
        } else null
        container.addView(TextView(ctx).apply {
            text = listOfNotNull(compare, getString(R.string.day_night_caption)).joinToString("\n")
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
            setTextColor(ContextCompat.getColor(ctx, R.color.text_tertiary))
        })
    }

    // ---------------------------------------------------------------- lifecycle

    override fun onStart() { super.onStart(); mapView.onStart() }
    override fun onResume() { super.onResume(); mapView.onResume() }
    override fun onPause() { mapView.onPause(); super.onPause() }
    override fun onStop() { mapView.onStop(); super.onStop() }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        _binding?.mapView?.onSaveInstanceState(outState)
    }

    @Deprecated("Deprecated in Java")
    override fun onLowMemory() {
        super.onLowMemory()
        _binding?.mapView?.onLowMemory()
    }

    override fun onDestroyView() {
        map = null
        mapView.onDestroy()
        _binding = null
        super.onDestroyView()
    }
}
