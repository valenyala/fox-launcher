package dev.foxlauncher.feature.gestures.navigation

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

/**
 * Back, Home and Recents, drawn by Fox over an app the user listed with buttons (task 9.8,
 * ADR-29), in place of switching the system's navigation, which relaunched the app. Android's
 * order, left to right. A tap acts when the finger lifts on the button it went down on; a touch
 * that slides off it does nothing. It covers the bottom of the app below: an overlay cannot make
 * the app's own window shorter.
 */
@SuppressLint("ViewConstructor")
internal class NavButtonBar(context: Context, private val perform: (NavAction) -> Unit) : View(context) {

    private val density = resources.displayMetrics.density
    private val glyph = GLYPH_DP * density

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pressedFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = GLYPH_STROKE_DP * density
    }
    private val path = Path()

    /** The button the finger went down on, until it lifts or leaves it. */
    private var pressed: NavAction? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    private fun actionAt(x: Float): NavAction = ORDER[(x / width * ORDER.size).toInt().coerceIn(0, ORDER.size - 1)]

    // Lint wants performClick from onTouchEvent; the bar's buttons act through perform, like the system's.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressed = actionAt(event.x)
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> if (pressed != null && (event.y < 0 || actionAt(event.x) != pressed)) {
                pressed = null
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                val action = pressed
                pressed = null
                invalidate()
                if (action != null) perform(action)
            }
            MotionEvent.ACTION_CANCEL -> {
                pressed = null
                invalidate()
            }
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val colors = NavColors.of(context)
        fill.color = colors.surface
        fill.alpha = SURFACE_ALPHA
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
        stroke.color = colors.onSurface
        pressedFill.color = colors.onSurface
        pressedFill.alpha = PRESSED_ALPHA
        val slot = width.toFloat() / ORDER.size
        val cy = height / 2f
        ORDER.forEachIndexed { i, action ->
            val cx = slot * (i + 0.5f)
            if (action == pressed) canvas.drawCircle(cx, cy, PRESSED_RADIUS_DP * density, pressedFill)
            drawGlyph(canvas, action, cx, cy)
        }
    }

    private fun drawGlyph(canvas: Canvas, action: NavAction, cx: Float, cy: Float) {
        val g = glyph
        when (action) {
            NavAction.BACK -> {
                path.reset()
                path.moveTo(cx + g * 0.4f, cy - g)
                path.lineTo(cx - g * 0.5f, cy)
                path.lineTo(cx + g * 0.4f, cy + g)
                canvas.drawPath(path, stroke)
            }
            NavAction.HOME -> canvas.drawCircle(cx, cy, g * 0.8f, stroke)
            NavAction.RECENTS -> canvas.drawRoundRect(cx - g * 0.8f, cy - g * 0.8f, cx + g * 0.8f, cy + g * 0.8f, g * 0.3f, g * 0.3f, stroke)
        }
    }

    companion object {
        /** About the system's own: on the POCO F3 the app area is 47 dp shorter with buttons (PLATFORM-NOTES G). */
        const val HEIGHT_DP = 48

        private val ORDER = listOf(NavAction.BACK, NavAction.HOME, NavAction.RECENTS)
        private const val GLYPH_DP = 8
        private const val GLYPH_STROKE_DP = 2.5f
        private const val PRESSED_RADIUS_DP = 20
        private const val SURFACE_ALPHA = 240
        private const val PRESSED_ALPHA = 40
    }
}
