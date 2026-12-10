package dev.foxlauncher.feature.gestures.navigation

import android.content.Context
import android.content.res.Configuration
import android.os.Build

/**
 * The colours of Fox's windows over other apps (the gesture feedback, the button bar): the
 * system's dark mode and, from Android 12, its accent; Fox orange before that. Those windows are
 * plain views, not Compose, so they cannot use `FoxTheme`.
 */
internal class NavColors(val surface: Int, val onSurface: Int, val accent: Int, val onAccent: Int) {

    companion object {
        fun of(context: Context): NavColors {
            val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            val accent = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                    context.getColor(if (night) android.R.color.system_accent1_200 else android.R.color.system_accent1_600)
                night -> FOX_ORANGE_ON_DARK
                else -> FOX_ORANGE
            }
            return if (night) {
                NavColors(surface = DARK_SURFACE, onSurface = DARK_ON_SURFACE, accent = accent, onAccent = DARK_ON_ACCENT)
            } else {
                NavColors(surface = LIGHT_SURFACE, onSurface = LIGHT_ON_SURFACE, accent = accent, onAccent = LIGHT_ON_ACCENT)
            }
        }

        // Fox's own theme (core/ui/theme/Color.kt): FoxOrange and the dark scheme's primary.
        private const val FOX_ORANGE = 0xFFE8622A.toInt()
        private const val FOX_ORANGE_ON_DARK = 0xFFFFB59B.toInt()
        private const val LIGHT_SURFACE = 0xFFF4F1EE.toInt()
        private const val LIGHT_ON_SURFACE = 0xFF2B2119.toInt()
        private const val LIGHT_ON_ACCENT = 0xFFFFFFFF.toInt()
        private const val DARK_SURFACE = 0xFF2E2622.toInt()
        private const val DARK_ON_SURFACE = 0xFFF1DFD7.toInt()
        private const val DARK_ON_ACCENT = 0xFF2B1206.toInt()
    }
}
