package app.torann.ui

import androidx.annotation.StringRes
import androidx.fragment.app.Fragment
import app.torann.R
import com.google.android.material.snackbar.Snackbar

/** Snackbar that sits above the floating nav bar instead of behind it. */
fun Fragment.snack(@StringRes text: Int, length: Int = Snackbar.LENGTH_LONG) {
    val root = view ?: return
    Snackbar.make(root, text, length)
        .setAnchorView(requireActivity().findViewById(R.id.navCard))
        .show()
}
