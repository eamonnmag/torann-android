package app.torann.ui

import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding

/** Adds the status-bar / cutout inset to this view's existing top padding (edge-to-edge). */
fun View.applyTopInsetPadding() {
    val initialTop = paddingTop
    ViewCompat.setOnApplyWindowInsetsListener(this) { v, insets ->
        val bars = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        )
        v.updatePadding(top = initialTop + bars.top)
        insets
    }
    ViewCompat.requestApplyInsets(this)
}

/** Adds the status-bar inset to this view's top margin. */
fun View.applyTopInsetMargin() {
    val lp = layoutParams as? android.view.ViewGroup.MarginLayoutParams ?: return
    val initialTop = lp.topMargin
    ViewCompat.setOnApplyWindowInsetsListener(this) { v, insets ->
        val top = insets.getInsets(WindowInsetsCompat.Type.systemBars()).top
        (v.layoutParams as android.view.ViewGroup.MarginLayoutParams).topMargin = initialTop + top
        v.requestLayout()
        insets
    }
    ViewCompat.requestApplyInsets(this)
}

/** Adds the navigation-bar inset to this view's existing bottom padding. */
fun View.applyBottomInsetPadding() {
    val initial = paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(this) { v, insets ->
        v.updatePadding(bottom = initial + insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom)
        insets
    }
    ViewCompat.requestApplyInsets(this)
}

/** Adds the navigation-bar inset to this view's bottom margin. */
fun View.applyBottomInsetMargin() {
    val lp = layoutParams as? android.view.ViewGroup.MarginLayoutParams ?: return
    val initial = lp.bottomMargin
    ViewCompat.setOnApplyWindowInsetsListener(this) { v, insets ->
        (v.layoutParams as android.view.ViewGroup.MarginLayoutParams).bottomMargin =
            initial + insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
        v.requestLayout()
        insets
    }
    ViewCompat.requestApplyInsets(this)
}

/** Adds system-bar insets to the top and/or bottom padding (single listener). */
fun View.applyInsetPadding(top: Boolean, bottom: Boolean) {
    val t0 = paddingTop
    val b0 = paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(this) { v, insets ->
        val bars = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        )
        v.updatePadding(
            top = if (top) t0 + bars.top else t0,
            bottom = if (bottom) b0 + bars.bottom else b0
        )
        insets
    }
    ViewCompat.requestApplyInsets(this)
}
