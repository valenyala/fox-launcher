package dev.foxlauncher.feature.gestures.navigation

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import dev.foxlauncher.core.common.FoxLog
import kotlin.math.hypot

/**
 * The floating dot over other apps (task 9.9, user request, ADR-30): a tap opens it into a row of
 * Back, Home, Recents, volume down and volume up beside it, in every app (ADR-31), then the
 * full-screen gestures switch where Fox can change them (task 9.11, ADR-32); a tap on an
 * item acts. Dragged, it follows the finger and snaps to
 * the nearer side edge when let go, at the height it was left, which [onMoved] hears so it is kept.
 * Idle, it fades so it is out of the way; open, it closes again after a while, on a touch
 * elsewhere, or after a navigation item or the switch. It is its own accessibility-overlay window, managed by
 * itself on the overlay thread: it takes the touches on its own few cells and nowhere else.
 */
@SuppressLint("ViewConstructor")
internal class NavDot(
    context: Context,
    private val windowManager: WindowManager,
    private val perform: (NavAction) -> Unit,
    private val onMoved: (NavDotPosition) -> Unit,
    private val switchFullScreenGestures: (Boolean) -> Unit,
) : View(context) {

    private val density = resources.displayMetrics.density
    private var cell = (CELL_DP * density).toInt()

    /** A cell's width in the open row: [cell], unless the row would not fit the screen. */
    private var rowCell = cell
    private var idleAlpha = IDLE_ALPHA
    private val margin = (MARGIN_DP * density).toInt()
    private val minTop = (MIN_TOP_DP * density).toInt()
    private val bottomMargin = (BOTTOM_MARGIN_DP * density).toInt()
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val audio = context.getSystemService(AudioManager::class.java)

    private var position = NavDotPosition.DEFAULT
    private var open = false

    /** The system's full-screen gestures on or off, or null where Fox cannot switch them: no switch in the row. */
    private var fullScreenGestures: Boolean? = null
    private var cells = NavDotCells.of(fullScreenGesturesSwitch = false)

    private val params = WindowManager.LayoutParams(
        cell,
        cell,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) fitInsetsTypes = 0
        title = "Fox navigation dot"
    }

    // The touch under way.
    private var downX = 0f
    private var downY = 0f
    private var dragLeft = 0
    private var dragTop = 0
    private var onDot = false
    private var dragging = false
    private var pressed: DotItem? = null
    private var snap: ValueAnimator? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = GLYPH_STROKE_DP * density
    }
    private val path = Path()

    private val fadeOut = Runnable { animate().alpha(idleAlpha).setDuration(FADE_MS) }
    private val closeLater = Runnable { setOpen(false) }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        outline.strokeWidth = density
    }

    /** A view's parent is its window's ViewRootImpl from addView to removeView (see NavigationOverlay). */
    private val added: Boolean
        get() = parent != null

    fun show() {
        if (added) return
        place()
        try {
            windowManager.addView(this, params)
        } catch (e: WindowManager.BadTokenException) {
            FoxLog.w("Navigation dot not added", e)
            return
        }
        wake()
    }

    fun hide() {
        snap?.cancel()
        removeCallbacks(fadeOut)
        removeCallbacks(closeLater)
        animate().cancel()
        open = false
        dragging = false
        pressed = null
        if (added) windowManager.removeViewImmediate(this)
    }

    /** The user's size, in dp, and how visible it stays while idle, from 0 to 1. */
    fun setStyle(sizeDp: Int, idleAlpha: Float) {
        val cell = (sizeDp * density).toInt()
        val faded = alpha < 1f
        this.idleAlpha = idleAlpha
        if (faded) {
            animate().cancel()
            alpha = idleAlpha
        }
        if (cell == this.cell) return
        this.cell = cell
        if (added && !dragging) relayout()
    }

    /** Where the user last left it, read back from the settings. */
    fun moveTo(position: NavDotPosition) {
        if (position == this.position || dragging || snap?.isRunning == true) return
        this.position = position
        if (added) relayout()
    }

    /** The system's full-screen gestures, as they change; null takes the switch out of the row. */
    fun setFullScreenGestures(on: Boolean?) {
        fullScreenGestures = on
        val cells = NavDotCells.of(fullScreenGesturesSwitch = on != null)
        if (cells !== this.cells) {
            this.cells = cells
            pressed = null
            // Only the open row's width changes; the closed dot is never dragged while open.
            if (added && open) {
                relayout()
                return
            }
        }
        invalidate()
    }

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        // A rotation: the same side, the same share of the height.
        if (added && !dragging) relayout()
    }

    private fun screenSize(): Pair<Int, Int> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        windowManager.currentWindowMetrics.bounds.let { it.width() to it.height() }
    } else {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        metrics.widthPixels to metrics.heightPixels
    }

    /** At rest: against its side, the row as wide as its cells when open. */
    private fun place() {
        val (width, height) = screenSize()
        params.gravity = Gravity.TOP or (if (position.right) Gravity.RIGHT else Gravity.LEFT)
        params.x = margin
        params.y = position.top(height, cell, minTop, bottomMargin)
        rowCell = cells.width(cell, width - 2 * margin)
        params.width = if (open) rowCell * cells.count else cell
        params.height = cell
    }

    private fun relayout() {
        place()
        if (added) windowManager.updateViewLayout(this, params)
        invalidate()
    }

    private fun setOpen(open: Boolean) {
        removeCallbacks(closeLater)
        if (open != this.open) {
            this.open = open
            pressed = null
            relayout()
        }
        if (open) postDelayed(closeLater, CLOSE_MS)
        wake()
    }

    /** Fully there, and fading again after a while unless open. */
    private fun wake() {
        removeCallbacks(fadeOut)
        animate().cancel()
        alpha = 1f
        if (!open) postDelayed(fadeOut, FADE_DELAY_MS)
    }

    private fun cellAt(x: Float): Int = if (x < 0) -1 else (x / rowCell).toInt()

    // Lint wants performClick from onTouchEvent; the dot's items act through perform, like the system's buttons.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_OUTSIDE -> if (open) setOpen(false)
            MotionEvent.ACTION_DOWN -> {
                // A touch during the glide lands it at once.
                snap?.end()
                removeCallbacks(closeLater)
                wake()
                downX = event.rawX
                downY = event.rawY
                val cell = cellAt(event.x)
                onDot = cell == cells.dotCell(position.right) || !open
                pressed = if (open) cells.itemAt(position.right, cell) else null
                if (pressed != null) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                if (onDot && !open && !dragging && hypot(dx, dy) > slop) startDrag()
                if (dragging) {
                    params.x = dragLeft + dx.toInt()
                    params.y = dragTop + dy.toInt()
                    windowManager.updateViewLayout(this, params)
                } else if (pressed != null && (event.y !in 0f..height.toFloat() || cells.itemAt(position.right, cellAt(event.x)) != pressed)) {
                    pressed = null
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                val item = pressed
                pressed = null
                when {
                    dragging -> endDrag()
                    item != null -> act(item)
                    onDot -> {
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        setOpen(!open)
                    }
                }
                onDot = false
                invalidate()
                removeCallbacks(closeLater)
                if (open) postDelayed(closeLater, CLOSE_MS) else wake()
            }
            MotionEvent.ACTION_CANCEL -> {
                if (dragging) endDrag()
                pressed = null
                onDot = false
                invalidate()
            }
        }
        return true
    }

    private fun act(item: DotItem) {
        when (item) {
            DotItem.BACK -> navigate(NavAction.BACK)
            DotItem.HOME -> navigate(NavAction.HOME)
            DotItem.RECENTS -> navigate(NavAction.RECENTS)
            // The system's own volume panel shows, as with the keys; the row stays open for more.
            DotItem.VOLUME_DOWN -> volume(AudioManager.ADJUST_LOWER)
            DotItem.VOLUME_UP -> volume(AudioManager.ADJUST_RAISE)
            // The app in front may resize or reload as the system's bar comes or goes: the row closes.
            DotItem.FULL_SCREEN_GESTURES -> fullScreenGestures?.let { on ->
                setOpen(false)
                switchFullScreenGestures(!on)
            }
        }
    }

    private fun navigate(action: NavAction) {
        setOpen(false)
        perform(action)
    }

    private fun volume(direction: Int) {
        audio.adjustSuggestedStreamVolume(direction, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI)
    }

    /** From its side's gravity to the left edge's, so the window follows the raw finger. */
    private fun startDrag() {
        dragging = true
        val width = screenSize().first
        dragLeft = if (position.right) width - margin - params.width else margin
        dragTop = params.y
        params.gravity = Gravity.TOP or Gravity.LEFT
        params.x = dragLeft
        windowManager.updateViewLayout(this, params)
    }

    /** Glides to the nearer side, then rests there and is kept. */
    private fun endDrag() {
        dragging = false
        val (width, height) = screenSize()
        val target = NavDotPosition.snap(params.x, params.y, width, height, cell, minTop, bottomMargin)
        val fromX = params.x
        val fromY = params.y
        val toX = if (target.right) width - margin - cell else margin
        val toY = target.top(height, cell, minTop, bottomMargin)
        snap = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SNAP_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val f = it.animatedFraction
                params.x = (fromX + (toX - fromX) * f).toInt()
                params.y = (fromY + (toY - fromY) * f).toInt()
                if (added) windowManager.updateViewLayout(this@NavDot, params)
            }
            doOnEnd {
                position = target
                if (added) relayout()
                onMoved(target)
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val colors = NavColors.of(context)
        val h = height.toFloat()
        fill.color = colors.surface
        fill.alpha = SURFACE_ALPHA
        outline.color = colors.onSurface
        outline.alpha = OUTLINE_ALPHA
        if (open) {
            canvas.drawRoundRect(0f, 0f, width.toFloat(), h, h / 2, h / 2, fill)
            canvas.drawRoundRect(0f, 0f, width.toFloat(), h, h / 2, h / 2, outline)
        } else {
            canvas.drawCircle(h / 2, h / 2, h * DOT_RADIUS, fill)
            canvas.drawCircle(h / 2, h / 2, h * DOT_RADIUS, outline)
        }
        stroke.color = colors.onSurface
        val count = if (open) cells.count else 1
        val w = if (open) rowCell.toFloat() else h
        // A narrowed row narrows its marks with it.
        val m = minOf(w, h)
        for (i in 0 until count) {
            val cx = w * (i + 0.5f)
            val item = if (open) cells.itemAt(position.right, i) else null
            if (item == null) {
                // The dot's own mark: a ring around a point.
                canvas.drawCircle(cx, h / 2, m * 0.2f, stroke)
                fill.color = colors.onSurface
                fill.alpha = 255
                canvas.drawCircle(cx, h / 2, m * 0.07f, fill)
                fill.color = colors.surface
                fill.alpha = SURFACE_ALPHA
                continue
            }
            if (item == pressed) {
                fill.color = colors.onSurface
                fill.alpha = PRESSED_ALPHA
                canvas.drawCircle(cx, h / 2, m * 0.4f, fill)
                fill.color = colors.surface
                fill.alpha = SURFACE_ALPHA
            }
            drawGlyph(canvas, item, cx, h / 2, m)
        }
    }

    private fun drawGlyph(canvas: Canvas, item: DotItem, cx: Float, cy: Float, size: Float) {
        // The glyphs grow and shrink with the dot.
        val g = size * GLYPH_DP / CELL_DP
        when (item) {
            DotItem.BACK -> {
                path.reset()
                path.moveTo(cx + g * 0.4f, cy - g)
                path.lineTo(cx - g * 0.5f, cy)
                path.lineTo(cx + g * 0.4f, cy + g)
                canvas.drawPath(path, stroke)
            }
            DotItem.HOME -> canvas.drawCircle(cx, cy, g * 0.8f, stroke)
            DotItem.RECENTS -> canvas.drawRoundRect(cx - g * 0.8f, cy - g * 0.8f, cx + g * 0.8f, cy + g * 0.8f, g * 0.3f, g * 0.3f, stroke)
            DotItem.VOLUME_DOWN, DotItem.VOLUME_UP -> {
                // A speaker, then a minus or a plus.
                val sx = cx - g * 0.5f
                path.reset()
                path.moveTo(sx - g * 0.8f, cy - g * 0.3f)
                path.lineTo(sx - g * 0.4f, cy - g * 0.3f)
                path.lineTo(sx + g * 0.1f, cy - g * 0.8f)
                path.lineTo(sx + g * 0.1f, cy + g * 0.8f)
                path.lineTo(sx - g * 0.4f, cy + g * 0.3f)
                path.lineTo(sx - g * 0.8f, cy + g * 0.3f)
                path.close()
                canvas.drawPath(path, stroke)
                val px = cx + g * 0.8f
                canvas.drawLine(px - g * 0.4f, cy, px + g * 0.4f, cy, stroke)
                if (item == DotItem.VOLUME_UP) canvas.drawLine(px, cy - g * 0.4f, px, cy + g * 0.4f, stroke)
            }
            DotItem.FULL_SCREEN_GESTURES -> {
                // A phone, with the gesture bar along its foot while full-screen gestures are on,
                // three button dots while they are off.
                canvas.drawRoundRect(cx - g * 0.8f, cy - g * 1.2f, cx + g * 0.8f, cy + g * 1.2f, g * 0.3f, g * 0.3f, stroke)
                val fy = cy + g * 0.7f
                if (fullScreenGestures == true) {
                    canvas.drawLine(cx - g * 0.4f, fy, cx + g * 0.4f, fy, stroke)
                } else {
                    val surface = fill.color
                    fill.color = stroke.color
                    for (k in -1..1) canvas.drawCircle(cx + k * g * 0.4f, fy, g * 0.13f, fill)
                    fill.color = surface
                }
            }
        }
    }

    private inline fun ValueAnimator.doOnEnd(crossinline block: () -> Unit) {
        addListener(object : android.animation.AnimatorListenerAdapter() {
            private var cancelled = false

            override fun onAnimationCancel(animation: android.animation.Animator) {
                cancelled = true
            }

            override fun onAnimationEnd(animation: android.animation.Animator) {
                // The dot taken down mid-glide: nothing to keep.
                if (!cancelled) block()
            }
        })
    }

    private companion object {
        /** The default size, which the glyphs are drawn for (`FoxSettings.DEFAULT_NAV_DOT_SIZE_DP`). */
        const val CELL_DP = 52f
        const val MARGIN_DP = 6
        const val MIN_TOP_DP = 48
        const val BOTTOM_MARGIN_DP = 64
        const val GLYPH_DP = 8f
        const val GLYPH_STROKE_DP = 2.5f
        const val DOT_RADIUS = 0.42f
        const val SURFACE_ALPHA = 235
        const val OUTLINE_ALPHA = 50
        const val PRESSED_ALPHA = 40
        const val IDLE_ALPHA = 0.45f
        const val FADE_DELAY_MS = 2_500L
        const val FADE_MS = 300L
        const val CLOSE_MS = 4_000L
        const val SNAP_MS = 180L
    }
}
