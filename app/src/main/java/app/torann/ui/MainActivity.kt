package app.torann.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.Fragment
import app.torann.R
import app.torann.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* each screen re-checks what it needs */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Phones: floating bottom bar, lifted above the gesture/nav bar (instead of letting
        // BottomNavigationView pad itself). Tablets (sw600dp layout): navigation rail.
        binding.bottomNav?.let { bar ->
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(bar) { _, insets -> insets }
        }
        binding.navCard?.applyBottomInsetMargin()
        binding.railCard?.let { card ->
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.navRail!!) { _, insets -> insets }
            val base = (card.layoutParams as android.view.ViewGroup.MarginLayoutParams).marginStart
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(card) { v, insets ->
                val left = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                        androidx.core.view.WindowInsetsCompat.Type.displayCutout()
                ).left
                (v.layoutParams as android.view.ViewGroup.MarginLayoutParams).marginStart = base + left
                v.requestLayout()
                insets
            }
        }
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.statusScrim) { v, insets ->
            val top = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars()).top
            v.layoutParams = v.layoutParams.apply { height = top }
            insets
        }

        ServiceConnectionManager.bind(this)

        if (savedInstanceState == null) {
            requestRuntimePermissions()
            switchTo(LiveFragment())
        }

        val nav: com.google.android.material.navigation.NavigationBarView = binding.bottomNav ?: binding.navRail!!
        nav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_live -> switchTo(LiveFragment())
                R.id.nav_history -> switchTo(HistoryFragment())
                R.id.nav_map -> switchTo(MapFragment())
            }
            true
        }
        // Don't rebuild the current screen when its tab is tapped again.
        nav.setOnItemReselectedListener { }
    }

    private fun switchTo(fragment: Fragment) {
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out)
            .replace(binding.fragmentContainer.id, fragment)
            .commit()
    }

    private fun requestRuntimePermissions() {
        val wanted = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (wanted.isNotEmpty()) permissionLauncher.launch(wanted.toTypedArray())
    }

    override fun onDestroy() {
        // Only drop the binding when the activity is really going away; a
        // running session keeps the (started) service alive regardless.
        if (isFinishing) ServiceConnectionManager.unbind(this)
        super.onDestroy()
    }
}
