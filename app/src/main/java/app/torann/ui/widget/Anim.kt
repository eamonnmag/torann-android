package app.torann.ui.widget

import android.animation.ValueAnimator
import android.os.Build

/** ValueAnimator.areAnimatorsEnabled() exists from API 26; assume enabled before that. */
internal fun animatorsEnabled(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()
