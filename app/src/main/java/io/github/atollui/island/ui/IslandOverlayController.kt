package io.github.atollui.island.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Choreographer
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.CycleInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import io.github.atollui.config.IslandConfig
import io.github.atollui.island.model.CompactStyle
import io.github.atollui.island.model.IslandAction
import io.github.atollui.island.model.IslandItem
import io.github.atollui.island.model.IslandStateManager
import io.github.atollui.island.model.ModuleType
import io.github.atollui.island.modules.MediaModule
import io.github.atollui.island.physics.CurveType
import io.github.atollui.island.physics.MorphTrack
import io.github.atollui.island.physics.SpringFloat
import kotlin.math.abs
import kotlin.math.roundToInt

class IslandOverlayController(
    private val context: Context,
    private val stateManager: IslandStateManager,
    private val isScreenLockedProvider: () -> Boolean,
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val density = context.resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    private var config = IslandConfig()
    private var screenOn = true
    private var landscapeHidden = false

    private var currentPrimary: IslandItem? = null
    private var currentSecondary: IslandItem? = null
    private var currentCount = 0
    private var expanded = false
    private var lastExpanded = false
    private var hiding = false
    private var windowAttached = false

    private var lastBoundId: String? = null
    private var lastBoundUpdatedMs: Long = -1L
    private var lastMediaTrackTitle: String? = null

    // dynamicSpot-faithful interruptible geometry tracks
    private val trackX = MorphTrack()
    private val trackY = MorphTrack()
    private val trackW = MorphTrack()
    private val trackH = MorphTrack()
    private val trackR = MorphTrack()
    private val trackCapsuleAlpha = MorphTrack(1f)
    private val trackCompactAlpha = MorphTrack(0f)
    private val trackExpandedAlpha = MorphTrack(0f)
    private val trackSecondarySlide = MorphTrack(0f)
    private val trackSecondaryAlpha = MorphTrack(0f)
    private val trackSwipeX = MorphTrack(0f)
    private val trackSwipeAlpha = MorphTrack(1f)

    // Springs for tactile touch press & continuous rubberband gesture recovery
    private val springPress = SpringFloat(
        initialValue = 1f,
        stiffness = 480f,
        dampingRatio = 0.80f,
        valueThreshold = 0.002f,
        velocityThreshold = 0.02f,
    )
    private val springDragX = SpringFloat(stiffness = 320f, dampingRatio = 0.88f)
    private val springDragY = SpringFloat(stiffness = 300f, dampingRatio = 0.86f)

    private var swipeDismissPendingId: String? = null

    private var choreographerRunning = false
    private var lastFrameNs = 0L

    private var latestGeom = GeometrySnapshot()
    private var animatingOrExpandedMode = false

    private var rootFrame: FrameLayout? = null
    private var capsuleFrame: FrameLayout? = null
    private var capsuleBg: ObsidianCapsuleDrawable? = null
    private var secondaryFrame: FrameLayout? = null
    private var secondaryBg: ObsidianCapsuleDrawable? = null
    private var secondaryIcon: IslandIconView? = null

    // Compact UI elements (dynamicSpot popup_first)
    private var compactRow: LinearLayout? = null
    private var compactLeftIcon: IslandIconView? = null
    private var compactLeftText: TextView? = null
    private var compactSpacer: View? = null
    private var compactRightText: TextView? = null
    private var compactRightIcon: IslandIconView? = null
    private var compactWave: WaveformView? = null

    // Expanded container & 3 dynamicSpot sub-cards
    private var expandedCol: FrameLayout? = null

    // Standard / System / Live expanded card
    private var expandedStdGroup: LinearLayout? = null
    private var expandedStdIcon: IslandIconView? = null
    private var expandedAppHeader: TextView? = null
    private var expandedTitle: TextView? = null
    private var expandedSubtitle: TextView? = null
    private var expandedMetaBadge: TextView? = null
    private var expandedStdProgress: CapsuleProgressView? = null
    private var expandedStdActions: LinearLayout? = null

    // Media expanded card (popup_music)
    private var expandedMediaGroup: LinearLayout? = null
    private var expandedMediaIcon: IslandIconView? = null
    private var expandedMediaTitle: TextView? = null
    private var expandedMediaArtist: TextView? = null
    private var expandedMediaWave: WaveformView? = null
    private var expandedMediaSeekRow: LinearLayout? = null
    private var expandedMediaTimeElapsed: TextView? = null
    private var expandedMediaSeekBar: CapsuleProgressView? = null
    private var expandedMediaTimeLeft: TextView? = null
    private var expandedMediaControls: LinearLayout? = null

    // Call expanded card (popup_call)
    private var expandedCallGroup: LinearLayout? = null
    private var expandedCallIcon: IslandIconView? = null
    private var expandedCallTime: TextView? = null
    private var expandedCallTitle: TextView? = null
    private var expandedCallActions: LinearLayout? = null

    private var compactFlipAnimator: ValueAnimator? = null
    private var expandedFlipAnimator: ValueAnimator? = null
    private var ringerShakeAnimator: Animator? = null

    private var winParams: WindowManager.LayoutParams? = null

    private val expiryRunnable = Runnable {
        val next = stateManager.purgeExpired(System.currentTimeMillis())
        scheduleNextExpiry(next)
    }

    private val liveTickRunnable = object : Runnable {
        override fun run() {
            val item = currentPrimary
            if (screenOn && !landscapeHidden && windowAttached && item != null) {
                updateDynamicTextAndProgress(item)
                if (item.chronometerBaseElapsedMs > 0L || (expanded && item.moduleType == ModuleType.MEDIA && item.isPlaying)) {
                    mainHandler.postDelayed(this, 1000L)
                }
            }
        }
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!choreographerRunning) return
            val dtSec = if (lastFrameNs == 0L) 0.016f else (frameTimeNanos - lastFrameNs) / 1_000_000_000f
            lastFrameNs = frameTimeNanos

            val anyMoving = trackX.step(dtSec) or
                trackY.step(dtSec) or
                trackW.step(dtSec) or
                trackH.step(dtSec) or
                trackR.step(dtSec) or
                trackCapsuleAlpha.step(dtSec) or
                trackCompactAlpha.step(dtSec) or
                trackExpandedAlpha.step(dtSec) or
                trackSecondarySlide.step(dtSec) or
                trackSecondaryAlpha.step(dtSec) or
                trackSwipeX.step(dtSec) or
                trackSwipeAlpha.step(dtSec) or
                springPress.step(dtSec) or
                springDragX.step(dtSec) or
                springDragY.step(dtSec)

            applyCurrentGeometryToViews()

            if (!anyMoving) {
                choreographerRunning = false
                lastFrameNs = 0L
                onAnimationsSettled()
            } else if (screenOn && windowAttached) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                choreographerRunning = false
                lastFrameNs = 0L
            }
        }
    }

    fun updateConfig(newConfig: IslandConfig) {
        this.config = newConfig
        if (!newConfig.enabled) {
            expanded = false
            lastExpanded = false
            hiding = false
            removeWindowImmediate()
            return
        }
        applyCutoutAwarePadding()
        val item = currentPrimary
        if (item != null && screenOn && !landscapeHidden) {
            bindItemContent(item)
            recomputeTargets(immediate = false, isConfigRefresh = true)
        }
    }

    fun updateDisplayState(isScreenOn: Boolean, isLandscapeHidden: Boolean, isLocked: Boolean) {
        val prevVisible = this.screenOn && !this.landscapeHidden
        this.screenOn = isScreenOn
        this.landscapeHidden = isLandscapeHidden
        val nowVisible = isScreenOn && !isLandscapeHidden

        if (!nowVisible) {
            mainHandler.removeCallbacks(liveTickRunnable)
            stopChoreographer()
            cancelMicroAnimators()
            if (expanded) {
                expanded = false
                lastExpanded = false
            }
            if (windowAttached) {
                rootFrame?.visibility = View.GONE
            }
            compactWave?.setState(0xFF60A5FA.toInt(), isPlaying = false, isScreenOn = false)
            expandedMediaWave?.setState(0xFF60A5FA.toInt(), isPlaying = false, isScreenOn = false)
        } else if (!prevVisible && currentPrimary != null && config.enabled) {
            bindItemContent(currentPrimary!!)
            recomputeTargets(immediate = true, isConfigRefresh = false)
            scheduleLiveTickIfNeeded(currentPrimary!!)
        } else if (isLocked && currentPrimary?.isSensitive == true) {
            bindItemContent(currentPrimary!!)
        }
    }

    fun onActiveStateChanged(primary: IslandItem?, secondary: IslandItem?, count: Int) {
        val prevId = currentPrimary?.id
        currentPrimary = primary
        currentSecondary = secondary
        currentCount = count

        if (primary == null || !config.enabled) {
            expanded = false
            lastExpanded = false
            mainHandler.removeCallbacks(liveTickRunnable)
            if (windowAttached) {
                animateHide()
            } else {
                hiding = false
            }
            scheduleNextExpiry(0L)
            return
        }

        val wasHiding = hiding
        hiding = false
        swipeDismissPendingId = null
        trackSwipeX.snapTo(0f)
        trackSwipeAlpha.snapTo(1f)

        if (prevId != null && prevId != primary.id && expanded) {
            if (primary.moduleType == ModuleType.SYSTEM_STATE || primary.moduleType == ModuleType.PREVIEW) {
                expanded = false
            }
        }

        if (screenOn && !landscapeHidden) {
            bindItemContent(primary)
            recomputeTargets(immediate = false, isConfigRefresh = false, forceEntranceTransition = wasHiding)
            scheduleLiveTickIfNeeded(primary)
        }
        scheduleNextExpiry(stateManager.earliestExpiry())
    }

    fun destroy() {
        mainHandler.removeCallbacksAndMessages(null)
        cancelMicroAnimators()
        stopChoreographer()
        removeWindowImmediate()
    }

    private fun scheduleNextExpiry(expiresAtMs: Long) {
        mainHandler.removeCallbacks(expiryRunnable)
        if (expiresAtMs > 0L) {
            val delay = (expiresAtMs - System.currentTimeMillis()).coerceAtLeast(50L)
            mainHandler.postDelayed(expiryRunnable, delay)
        }
    }

    private fun scheduleLiveTickIfNeeded(item: IslandItem) {
        mainHandler.removeCallbacks(liveTickRunnable)
        if (screenOn && !landscapeHidden &&
            (item.chronometerBaseElapsedMs > 0L || (expanded && item.moduleType == ModuleType.MEDIA && item.isPlaying))
        ) {
            mainHandler.postDelayed(liveTickRunnable, 1000L)
        }
    }

    private fun isReducedMotion(): Boolean {
        return try {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        } catch (_: Throwable) {
            false
        }
    }

    private fun ensureViewsCreated() {
        if (rootFrame != null) return

        val outer = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
        }

        val secBg = ObsidianCapsuleDrawable(
            cornerRadiusPx = dpF(config.pillHeightDp * 0.5f),
            glassyStyle = config.capsuleStyle == 1,
        )
        secondaryBg = secBg
        val secIcon = IslandIconView(context)
        secondaryIcon = secIcon
        val secSize = dp(config.pillHeightDp)
        val secFrame = FrameLayout(context).apply {
            background = secBg
            clipChildren = true
            clipToPadding = true
            elevation = dpF(6f)
            visibility = View.GONE
            alpha = 0f
            val iconPad = dp(6)
            addView(
                secIcon,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT).apply {
                    setMargins(iconPad, iconPad, iconPad, iconPad)
                },
            )
            setOnClickListener {
                triggerHaptic(this)
                if (!expanded && currentSecondary != null) {
                    stateManager.cycleNext(true)
                }
            }
        }
        secondaryFrame = secFrame
        outer.addView(secFrame, FrameLayout.LayoutParams(secSize, secSize))

        val bg = ObsidianCapsuleDrawable(
            cornerRadiusPx = dpF(config.pillHeightDp * 0.5f),
            glassyStyle = config.capsuleStyle == 1,
        )
        capsuleBg = bg

        val cap = object : FrameLayout(context) {
            private var downX = 0f
            private var downY = 0f
            private var dragging = false
            private var velocityTracker: VelocityTracker? = null

            override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = ev.rawX
                        downY = ev.rawY
                        dragging = false
                        velocityTracker?.recycle()
                        velocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
                        springPress.setTarget(if (expanded) 0.985f else 1.045f, isReducedMotion())
                        startChoreographer()
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = ev.rawX - downX
                        val dy = ev.rawY - downY
                        if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                            dragging = true
                            return true
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        springPress.setTarget(1f, isReducedMotion())
                        startChoreographer()
                        velocityTracker?.recycle()
                        velocityTracker = null
                    }
                }
                return false
            }

            override fun onTouchEvent(ev: MotionEvent): Boolean {
                velocityTracker?.addMovement(ev)
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = ev.rawX
                        downY = ev.rawY
                        dragging = false
                        if (velocityTracker == null) {
                            velocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
                        }
                        springPress.setTarget(if (expanded) 0.985f else 1.045f, isReducedMotion())
                        startChoreographer()
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = ev.rawX - downX
                        val dy = ev.rawY - downY
                        if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                            dragging = true
                        }
                        if (dragging) {
                            if (expanded) {
                                val nextY = if (dy > 0f) {
                                    dy * 0.04f
                                } else {
                                    dy.coerceAtLeast(-dpF(88f))
                                }
                                springDragY.snapTo(nextY)
                                springDragX.snapTo(SpringFloat.rubberband(dx, dpF(48f)))
                            } else {
                                val p = currentPrimary
                                val swipeable = p != null && p.expiresAtMs > 0L && currentCount <= 1
                                springDragX.snapTo(
                                    if (swipeable) dx else SpringFloat.rubberband(dx, dpF(52f), 0.35f),
                                )
                                springDragY.snapTo(
                                    if (dy > 0f) SpringFloat.rubberband(dy, dpF(36f), 0.45f) else 0f,
                                )
                            }
                            applyCurrentGeometryToViews()
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        springPress.setTarget(1f, isReducedMotion())
                        velocityTracker?.computeCurrentVelocity(1000)
                        val vx = velocityTracker?.xVelocity ?: 0f
                        val vy = velocityTracker?.yVelocity ?: 0f
                        val dx = ev.rawX - downX
                        val dy = ev.rawY - downY
                        velocityTracker?.recycle()
                        velocityTracker = null

                        if (dragging) {
                            if (expanded) {
                                if (dy < -dpF(30f) || vy < -650f) {
                                    triggerHaptic(this)
                                    springDragY.velocity = vy
                                    springDragY.setTarget(0f, isReducedMotion())
                                    springDragX.setTarget(0f, isReducedMotion())
                                    setExpanded(false)
                                } else if (dy > dpF(60f) && currentPrimary?.contentIntent != null) {
                                    springDragY.setTarget(0f, isReducedMotion())
                                    springDragX.setTarget(0f, isReducedMotion())
                                    launchPrimaryIntent()
                                } else {
                                    springDragY.velocity = vy
                                    springDragX.velocity = vx
                                    springDragY.setTarget(0f, isReducedMotion())
                                    springDragX.setTarget(0f, isReducedMotion())
                                }
                            } else {
                                val p = currentPrimary
                                val swipeDismissible = p != null && p.expiresAtMs > 0L && currentCount <= 1
                                if (abs(dx) > dpF(40f) || abs(vx) > 550f) {
                                    triggerHaptic(this)
                                    if (swipeDismissible) {
                                        startSwipeDismiss(p, dx, vx)
                                    } else {
                                        springDragX.velocity = vx
                                        springDragY.velocity = vy
                                        springDragX.setTarget(0f, isReducedMotion())
                                        springDragY.setTarget(0f, isReducedMotion())
                                        stateManager.cycleNext(dx < 0f)
                                    }
                                } else {
                                    springDragX.velocity = vx
                                    springDragY.velocity = vy
                                    springDragX.setTarget(0f, isReducedMotion())
                                    springDragY.setTarget(0f, isReducedMotion())
                                    if (dy > dpF(28f) || vy > 580f) {
                                        triggerHaptic(this)
                                        setExpanded(true)
                                    }
                                }
                            }
                            startChoreographer()
                        } else {
                            triggerHaptic(this)
                            if (!expanded) {
                                setExpanded(true)
                            } else {
                                launchPrimaryIntent()
                            }
                        }
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        springPress.setTarget(1f, isReducedMotion())
                        springDragX.setTarget(0f, isReducedMotion())
                        springDragY.setTarget(0f, isReducedMotion())
                        velocityTracker?.recycle()
                        velocityTracker = null
                        startChoreographer()
                        return true
                    }
                    MotionEvent.ACTION_OUTSIDE -> {
                        if (expanded) {
                            setExpanded(false)
                        }
                        return false
                    }
                }
                return super.onTouchEvent(ev)
            }
        }.apply {
            background = bg
            clipChildren = true
            clipToPadding = true
            elevation = dpF(8f)
        }

        outer.setOnTouchListener { _, ev ->
            if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE ||
                (ev.actionMasked == MotionEvent.ACTION_DOWN && expanded)
            ) {
                setExpanded(false)
                true
            } else {
                false
            }
        }

        buildCompactLayout(cap)
        buildExpandedLayout(cap)
        outer.addView(cap, FrameLayout.LayoutParams(dp(config.pillWidthDp), dp(config.pillHeightDp)))

        rootFrame = outer
        capsuleFrame = cap
    }

    private fun buildCompactLayout(parent: FrameLayout) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(7), 0, dp(7), 0)
        }
        val leftIcon = IslandIconView(context)
        val leftIconLp = LinearLayout.LayoutParams(dp(21), dp(21))

        val leftText = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            includeFontPadding = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            visibility = View.GONE
        }
        val leftTextLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(6)
        }

        val spacer = View(context)
        val spacerLp = LinearLayout.LayoutParams(0, 1, 1f)

        val rightText = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            includeFontPadding = false
            fontFeatureSettings = "tnum"
            maxLines = 1
            visibility = View.GONE
        }
        val rightTextLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(6)
        }

        val rightIcon = IslandIconView(context).apply {
            visibility = View.GONE
        }
        val rightIconLp = LinearLayout.LayoutParams(dp(21), dp(21)).apply {
            marginStart = dp(6)
        }

        val wave = WaveformView(context).apply {
            visibility = View.GONE
        }
        val waveLp = LinearLayout.LayoutParams(dp(24), dp(15)).apply {
            marginStart = dp(6)
        }

        row.addView(leftIcon, leftIconLp)
        row.addView(leftText, leftTextLp)
        row.addView(spacer, spacerLp)
        row.addView(rightText, rightTextLp)
        row.addView(rightIcon, rightIconLp)
        row.addView(wave, waveLp)

        parent.addView(row, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        compactRow = row
        compactLeftIcon = leftIcon
        compactLeftText = leftText
        compactSpacer = spacer
        compactRightText = rightText
        compactRightIcon = rightIcon
        compactWave = wave
        applyCutoutAwarePadding()
    }

    /**
     * Left/right cutout presets need their own content geometry: with the punch-hole on the
     * left edge, the icon column would otherwise be painted straight underneath the camera.
     * Centre keeps the symmetric 7dp padding; side presets reserve `cutoutAvoidDp` on the
     * camera side (dynamicSpot's seekGlowX does the same by shifting the whole window).
     */
    private fun applyCutoutAwarePadding() {
        val row = compactRow ?: return
        val base = dp(7)
        val avoid = dp(config.cutoutAvoidDp)
        when (config.cutoutPreset) {
            0 -> row.setPadding(base + avoid, 0, base, 0)
            2 -> row.setPadding(base, 0, base + avoid, 0)
            else -> row.setPadding(base, 0, base, 0)
        }
    }

    private fun buildExpandedLayout(parent: FrameLayout) {
        val container = FrameLayout(context).apply {
            visibility = View.GONE
            alpha = 0f
        }

        // 1. Standard / System / Live expanded card
        val stdCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            visibility = View.GONE
        }
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val stdIcon = IslandIconView(context)
        val stdIconLp = LinearLayout.LayoutParams(dp(50), dp(50)).apply {
            marginEnd = dp(12)
        }
        val stdTextCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val stdTextColLp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

        val appHeader = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            includeFontPadding = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            visibility = View.GONE
        }
        val stdTitle = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val stdSub = TextView(context).apply {
            setTextColor(0x95FFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
        }
        stdTextCol.addView(appHeader)
        stdTextCol.addView(stdTitle)
        stdTextCol.addView(stdSub)

        val metaBadge = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            fontFeatureSettings = "tnum"
            maxLines = 1
            visibility = View.GONE
        }
        val metaLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(8)
        }
        headerRow.addView(stdIcon, stdIconLp)
        headerRow.addView(stdTextCol, stdTextColLp)
        headerRow.addView(metaBadge, metaLp)
        stdCol.addView(headerRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val stdProg = CapsuleProgressView(context).apply {
            visibility = View.GONE
        }
        stdCol.addView(
            stdProg,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(4)).apply {
                topMargin = dp(10)
            },
        )

        val stdActions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
        }
        stdCol.addView(
            stdActions,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            },
        )

        // 2. Media expanded card (dynamicSpot popup_music)
        val mediaCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(15), dp(16), dp(14))
            visibility = View.GONE
        }
        val mediaTop = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val mediaIcon = IslandIconView(context).apply {
            setOnClickListener {
                triggerHaptic(this)
                launchPrimaryIntent()
            }
        }
        val mediaIconLp = LinearLayout.LayoutParams(dp(56), dp(56)).apply {
            marginEnd = dp(12)
        }
        val mediaInfo = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val mediaInfoLp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        val mediaTitle = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val mediaArtist = TextView(context).apply {
            setTextColor(0x95FFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        mediaInfo.addView(mediaTitle)
        mediaInfo.addView(mediaArtist)
        val mediaWave = WaveformView(context)
        val mediaWaveLp = LinearLayout.LayoutParams(dp(30), dp(22)).apply {
            marginStart = dp(8)
        }
        mediaTop.addView(mediaIcon, mediaIconLp)
        mediaTop.addView(mediaInfo, mediaInfoLp)
        mediaTop.addView(mediaWave, mediaWaveLp)
        mediaCol.addView(mediaTop, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val seekRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
        }
        val timeElapsed = TextView(context).apply {
            setTextColor(0x95FFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            fontFeatureSettings = "tnum"
            includeFontPadding = false
        }
        val seekBar = CapsuleProgressView(context)
        val timeLeft = TextView(context).apply {
            setTextColor(0x95FFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            fontFeatureSettings = "tnum"
            includeFontPadding = false
        }
        seekRow.addView(timeElapsed, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        seekRow.addView(
            seekBar,
            LinearLayout.LayoutParams(0, dp(4), 1f).apply {
                marginStart = dp(8)
                marginEnd = dp(8)
            },
        )
        seekRow.addView(timeLeft, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        mediaCol.addView(
            seekRow,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(10)
            },
        )

        val controlsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        mediaCol.addView(
            controlsRow,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(10)
            },
        )

        // 3. Call expanded card (dynamicSpot popup_call)
        val callRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            visibility = View.GONE
        }
        val callIcon = IslandIconView(context)
        val callIconLp = LinearLayout.LayoutParams(dp(50), dp(50)).apply {
            marginEnd = dp(10)
        }
        val callInfoCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val callTime = TextView(context).apply {
            setTextColor(0xFF30D158.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            fontFeatureSettings = "tnum"
            includeFontPadding = false
            maxLines = 1
        }
        val callTitle = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        callInfoCol.addView(callTime)
        callInfoCol.addView(callTitle)
        val callActionsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        callRow.addView(callIcon, callIconLp)
        callRow.addView(callInfoCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        callRow.addView(callActionsRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        container.addView(stdCol, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        container.addView(mediaCol, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        container.addView(callRow, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))

        parent.addView(container, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        expandedCol = container
        expandedStdGroup = stdCol
        expandedStdIcon = stdIcon
        expandedAppHeader = appHeader
        expandedTitle = stdTitle
        expandedSubtitle = stdSub
        expandedMetaBadge = metaBadge
        expandedStdProgress = stdProg
        expandedStdActions = stdActions

        expandedMediaGroup = mediaCol
        expandedMediaIcon = mediaIcon
        expandedMediaTitle = mediaTitle
        expandedMediaArtist = mediaArtist
        expandedMediaWave = mediaWave
        expandedMediaSeekRow = seekRow
        expandedMediaTimeElapsed = timeElapsed
        expandedMediaSeekBar = seekBar
        expandedMediaTimeLeft = timeLeft
        expandedMediaControls = controlsRow

        expandedCallGroup = callRow
        expandedCallIcon = callIcon
        expandedCallTime = callTime
        expandedCallTitle = callTitle
        expandedCallActions = callActionsRow
    }

    private fun bindItemContent(item: IslandItem) {
        ensureViewsCreated()
        val locked = isScreenLockedProvider()
        val maskSensitive = locked && item.isSensitive

        val dispTitle = if (maskSensitive) {
            item.badgeText.ifEmpty { "新通知" }
        } else {
            item.title
        }
        val dispSub = if (maskSensitive) {
            "锁屏状态已隐藏详细内容"
        } else {
            item.subtitle
        }

        val trackChanged = item.moduleType == ModuleType.MEDIA &&
            lastMediaTrackTitle != null &&
            lastMediaTrackTitle != dispTitle &&
            windowAttached &&
            !isReducedMotion()

        // 1. Secondary Bubble
        val sec = currentSecondary
        if (sec != null) {
            val secType = if (sec.expandedIconType != IslandIconType.NONE) sec.expandedIconType else sec.iconType
            secondaryIcon?.setIcon(sec.icon, secType, sec.accentColor, circle = sec.moduleType != ModuleType.MEDIA, progress = sec.progress)
        }

        // 2. Compact Row (dynamicSpot popup_first)
        bindCompactRow(item, dispTitle, trackChanged)

        // 3. Expanded Card (Standard / Media / Call)
        when {
            item.moduleType == ModuleType.MEDIA -> {
                expandedStdGroup?.visibility = View.GONE
                expandedCallGroup?.visibility = View.GONE
                expandedMediaGroup?.visibility = View.VISIBLE
                bindMediaExpanded(item, dispTitle, dispSub, trackChanged)
            }
            item.compactLayoutStyle == CompactStyle.CALL && !maskSensitive -> {
                expandedStdGroup?.visibility = View.GONE
                expandedMediaGroup?.visibility = View.GONE
                expandedCallGroup?.visibility = View.VISIBLE
                bindCallExpanded(item, dispTitle, dispSub)
            }
            else -> {
                expandedMediaGroup?.visibility = View.GONE
                expandedCallGroup?.visibility = View.GONE
                expandedStdGroup?.visibility = View.VISIBLE
                bindStandardExpanded(item, dispTitle, dispSub, maskSensitive)
            }
        }

        if (item.moduleType == ModuleType.MEDIA) {
            lastMediaTrackTitle = dispTitle
        } else {
            lastMediaTrackTitle = null
        }

        val isNewAppearance = item.id != lastBoundId || item.updatedAtMs != lastBoundUpdatedMs
        lastBoundId = item.id
        lastBoundUpdatedMs = item.updatedAtMs
        if (isNewAppearance && item.shakeOnShow && !isReducedMotion()) {
            playRingerShakeAnimation()
        }

        updateDynamicTextAndProgress(item)

        capsuleBg?.update(
            cornerRadiusPx = trackR.value,
            glassyStyle = config.capsuleStyle == 1,
            accentColor = item.accentColor,
            density = density,
        )
    }

    private fun bindCompactRow(item: IslandItem, dispTitle: String, trackChanged: Boolean) {
        val leftIcon = compactLeftIcon ?: return
        val leftText = compactLeftText ?: return
        val rightText = compactRightText ?: return
        val rightIcon = compactRightIcon ?: return
        val wave = compactWave ?: return

        val iconCircleSize = (dp(config.pillHeightDp) - dp(11)).coerceIn(dp(18), dp(28))
        val badgeH = (dp(config.pillHeightDp) - dp(12)).coerceIn(dp(16), dp(24))
        val badgeW = (badgeH * 1.48f).roundToInt()

        fun sizeIconView(v: IslandIconView, type: IslandIconType, hasBitmap: Boolean) {
            val lp = v.layoutParams as LinearLayout.LayoutParams
            if (!hasBitmap && type.isWideBadge()) {
                if (lp.width != badgeW || lp.height != badgeH) {
                    lp.width = badgeW
                    lp.height = badgeH
                    v.layoutParams = lp
                }
            } else {
                if (lp.width != iconCircleSize || lp.height != iconCircleSize) {
                    lp.width = iconCircleSize
                    lp.height = iconCircleSize
                    v.layoutParams = lp
                }
            }
        }

        val isNarrowCenter = config.cutoutPreset == 1 && config.pillWidthDp < 132

        when (item.compactLayoutStyle) {
            CompactStyle.SYSTEM_TEXT_LEFT -> {
                leftIcon.visibility = View.GONE
                leftText.visibility = View.VISIBLE
                leftText.text = dispTitle
                leftText.setTextColor(Color.WHITE)

                wave.setState(item.accentColor, isPlaying = false, isScreenOn = false)
                wave.visibility = View.GONE

                if (item.rightIconType != IslandIconType.NONE) {
                    rightIcon.visibility = View.VISIBLE
                    sizeIconView(rightIcon, item.rightIconType, hasBitmap = false)
                    rightIcon.setIcon(null, item.rightIconType, item.accentColor, circle = true, progress = item.progress)
                } else {
                    rightIcon.visibility = View.GONE
                }
            }
            CompactStyle.RINGER -> {
                leftIcon.visibility = View.VISIBLE
                sizeIconView(leftIcon, item.iconType, hasBitmap = false)
                leftIcon.setIcon(null, item.iconType, item.accentColor, circle = true)

                leftText.visibility = View.GONE
                wave.setState(item.accentColor, isPlaying = false, isScreenOn = false)
                wave.visibility = View.GONE
                rightIcon.visibility = View.GONE
            }
            CompactStyle.MEDIA -> {
                leftIcon.visibility = View.VISIBLE
                sizeIconView(leftIcon, item.iconType, hasBitmap = item.icon != null)
                if (trackChanged) {
                    playIconFlipAnimation(leftIcon, isCompact = true) {
                        leftIcon.setIcon(item.icon, item.iconType, item.accentColor, circle = true)
                    }
                } else {
                    leftIcon.setIcon(item.icon, item.iconType, item.accentColor, circle = true)
                }
                leftText.visibility = View.GONE
                rightText.visibility = View.GONE
                if (item.isPlaying) {
                    wave.visibility = View.VISIBLE
                    wave.setState(item.accentColor, isPlaying = true, isScreenOn = screenOn)
                    rightIcon.visibility = View.GONE
                } else {
                    wave.setState(item.accentColor, isPlaying = false, isScreenOn = false)
                    wave.visibility = View.GONE
                    rightIcon.visibility = View.VISIBLE
                    sizeIconView(rightIcon, IslandIconType.WAVEFORM_STATIC, hasBitmap = false)
                    rightIcon.setIcon(null, IslandIconType.WAVEFORM_STATIC, item.accentColor, circle = false)
                }
            }
            CompactStyle.TIMER, CompactStyle.RECORDING, CompactStyle.DOWNLOAD -> {
                leftIcon.visibility = View.VISIBLE
                sizeIconView(leftIcon, item.iconType, hasBitmap = item.icon != null)
                leftIcon.setIcon(item.icon, item.iconType, item.accentColor, circle = true, progress = item.progress)
                leftText.visibility = View.GONE
                wave.setState(item.accentColor, isPlaying = false, isScreenOn = false)
                wave.visibility = View.GONE
                rightIcon.visibility = View.GONE
            }
            CompactStyle.CALL -> {
                leftIcon.visibility = View.VISIBLE
                sizeIconView(leftIcon, item.iconType, hasBitmap = item.icon != null)
                leftIcon.setIcon(item.icon, item.iconType, item.accentColor, circle = true)
                leftText.visibility = View.GONE
                wave.setState(item.accentColor, isPlaying = false, isScreenOn = false)
                wave.visibility = View.GONE
                if (item.chronometerBaseElapsedMs <= 0L && item.rightIconType != IslandIconType.NONE) {
                    rightIcon.visibility = View.VISIBLE
                    sizeIconView(rightIcon, item.rightIconType, hasBitmap = false)
                    rightIcon.setIcon(null, item.rightIconType, item.accentColor, circle = true)
                } else {
                    rightIcon.visibility = View.GONE
                }
            }
            CompactStyle.STANDARD -> {
                leftIcon.visibility = View.VISIBLE
                sizeIconView(leftIcon, item.iconType, hasBitmap = item.icon != null)
                leftIcon.setIcon(item.icon, item.iconType, item.accentColor, circle = true, progress = item.progress)
                if (isNarrowCenter) {
                    leftText.visibility = View.GONE
                } else {
                    leftText.visibility = View.VISIBLE
                    leftText.text = dispTitle
                    leftText.setTextColor(Color.WHITE)
                }
                wave.setState(item.accentColor, isPlaying = false, isScreenOn = false)
                wave.visibility = View.GONE
                if (item.rightIconType != IslandIconType.NONE && item.chronometerBaseElapsedMs <= 0L) {
                    rightIcon.visibility = View.VISIBLE
                    sizeIconView(rightIcon, item.rightIconType, hasBitmap = false)
                    rightIcon.setIcon(null, item.rightIconType, item.accentColor, circle = true)
                } else {
                    rightIcon.visibility = View.GONE
                }
            }
        }
    }

    private fun bindStandardExpanded(item: IslandItem, dispTitle: String, dispSub: String, maskSensitive: Boolean) {
        val expType = if (item.expandedIconType != IslandIconType.NONE) item.expandedIconType else item.iconType
        val isWide = item.icon == null && expType.isWideBadge()
        expandedStdIcon?.let { v ->
            val lp = v.layoutParams as LinearLayout.LayoutParams
            val targetW = if (isWide) dp(54) else dp(50)
            val targetH = if (isWide) dp(38) else dp(50)
            if (lp.width != targetW || lp.height != targetH) {
                lp.width = targetW
                lp.height = targetH
                v.layoutParams = lp
            }
            v.setIcon(item.icon, expType, item.accentColor, circle = item.moduleType != ModuleType.MEDIA, progress = item.progress)
        }

        val showAppHeader = item.moduleType == ModuleType.NOTIFICATION &&
            item.badgeText.isNotBlank() &&
            item.badgeText != dispTitle &&
            !maskSensitive
        if (showAppHeader) {
            expandedAppHeader?.visibility = View.VISIBLE
            expandedAppHeader?.text = item.badgeText
            expandedAppHeader?.setTextColor(item.accentColor)
        } else {
            expandedAppHeader?.visibility = View.GONE
        }

        expandedTitle?.text = dispTitle
        expandedSubtitle?.text = dispSub
        expandedSubtitle?.visibility = if (dispSub.isBlank()) View.GONE else View.VISIBLE
        expandedMetaBadge?.setTextColor(item.accentColor)

        if (item.progress in 0..item.progressMax) {
            expandedStdProgress?.visibility = View.VISIBLE
            expandedStdProgress?.setProgressState(item.progress, item.progressMax, item.accentColor)
        } else {
            expandedStdProgress?.visibility = View.GONE
        }

        rebuildStandardActionButtons(item, maskSensitive)
    }

    private fun bindMediaExpanded(item: IslandItem, dispTitle: String, dispSub: String, trackChanged: Boolean) {
        expandedMediaIcon?.let { v ->
            if (trackChanged) {
                playIconFlipAnimation(v, isCompact = false) {
                    v.setIcon(item.icon, item.iconType, item.accentColor, circle = false)
                }
            } else {
                v.setIcon(item.icon, item.iconType, item.accentColor, circle = false)
            }
        }
        expandedMediaTitle?.text = dispTitle
        expandedMediaArtist?.text = dispSub
        expandedMediaArtist?.visibility = if (dispSub.isBlank()) View.GONE else View.VISIBLE
        expandedMediaWave?.setState(item.accentColor, item.isPlaying, screenOn)

        val row = expandedMediaControls ?: return
        row.removeAllViews()
        val acts = if (item.actions.isNotEmpty()) {
            item.actions
        } else {
            listOf(
                IslandAction("上一首", actionTag = MediaModule.ACTION_PREV, iconType = IslandIconType.MEDIA_PREV),
                IslandAction(
                    if (item.isPlaying) "暂停" else "播放",
                    actionTag = MediaModule.ACTION_PLAY_PAUSE,
                    iconType = if (item.isPlaying) IslandIconType.MEDIA_PAUSE else IslandIconType.MEDIA_PLAY,
                ),
                IslandAction("下一首", actionTag = MediaModule.ACTION_NEXT, iconType = IslandIconType.MEDIA_NEXT),
            )
        }
        for (act in acts) {
            val btn = IslandIconView(context).apply {
                setIcon(null, act.iconType, Color.WHITE, circle = true)
                setOnClickListener {
                    triggerHaptic(this)
                    handleActionClick(item, act)
                }
            }
            val lp = LinearLayout.LayoutParams(dp(44), dp(44)).apply {
                marginStart = dp(18)
                marginEnd = dp(18)
            }
            row.addView(btn, lp)
        }
    }

    private fun bindCallExpanded(item: IslandItem, dispTitle: String, dispSub: String) {
        expandedCallIcon?.setIcon(item.icon, item.iconType, item.accentColor, circle = true)
        expandedCallTitle?.text = dispTitle
        if (item.chronometerBaseElapsedMs <= 0L) {
            expandedCallTime?.text = dispSub.ifBlank { "通话中" }
        }
        val row = expandedCallActions ?: return
        row.removeAllViews()
        for (act in item.actions) {
            if (act.iconType != IslandIconType.NONE) {
                val btn = IslandIconView(context).apply {
                    setIcon(null, act.iconType, Color.WHITE, circle = true)
                    setOnClickListener {
                        triggerHaptic(this)
                        handleActionClick(item, act)
                    }
                }
                row.addView(
                    btn,
                    LinearLayout.LayoutParams(dp(44), dp(44)).apply {
                        marginStart = dp(6)
                    },
                )
            } else {
                row.addView(
                    makeActionPill(act.label, weighted = false) {
                        handleActionClick(item, act)
                    },
                )
            }
        }
    }

    private fun updateDynamicTextAndProgress(item: IslandItem) {
        val rightText = compactRightText
        val metaBadge = expandedMetaBadge
        when {
            item.chronometerBaseElapsedMs > 0L -> {
                val formatted = formatChronometer(item.chronometerBaseElapsedMs, item.isCountDown)
                rightText?.visibility = View.VISIBLE
                rightText?.text = formatted
                rightText?.setTextColor(item.accentColor)
                metaBadge?.visibility = View.VISIBLE
                metaBadge?.text = formatted
                expandedCallTime?.text = formatted
            }
            item.compactLayoutStyle == CompactStyle.SYSTEM_TEXT_LEFT && item.badgeText.isNotBlank() -> {
                rightText?.visibility = View.VISIBLE
                rightText?.text = item.badgeText
                rightText?.setTextColor(item.accentColor)
                metaBadge?.visibility = View.VISIBLE
                metaBadge?.text = item.badgeText
            }
            item.compactLayoutStyle == CompactStyle.RINGER && item.badgeText.isNotBlank() -> {
                rightText?.visibility = View.VISIBLE
                rightText?.text = item.badgeText
                rightText?.setTextColor(item.accentColor)
                metaBadge?.visibility = View.VISIBLE
                metaBadge?.text = item.badgeText
            }
            item.compactLayoutStyle == CompactStyle.DOWNLOAD && item.badgeText.isNotBlank() -> {
                rightText?.visibility = View.VISIBLE
                rightText?.text = item.badgeText
                rightText?.setTextColor(item.accentColor)
                metaBadge?.visibility = View.VISIBLE
                metaBadge?.text = item.badgeText
            }
            else -> {
                // Keep notification compact pill clean (avoid overlapping text badge with reply/chevron icon)
                rightText?.visibility = View.GONE
                if (item.badgeText.isNotBlank() && item.moduleType != ModuleType.MEDIA && item.moduleType != ModuleType.NOTIFICATION) {
                    metaBadge?.visibility = View.VISIBLE
                    metaBadge?.text = item.badgeText
                } else {
                    metaBadge?.visibility = View.GONE
                }
            }
        }

        if (item.moduleType == ModuleType.MEDIA) {
            if (!config.mediaShowProgress) {
                expandedMediaSeekRow?.visibility = View.GONE
                return
            }
            var updatedFromSession = false
            if (item.mediaController != null) {
                try {
                    val st = item.mediaController.playbackState
                    val dur = item.mediaController.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
                    if (st != null && dur > 0L) {
                        val elapsedSinceUpdate = if (st.state == PlaybackState.STATE_PLAYING && st.lastPositionUpdateTime > 0) {
                            ((SystemClock.elapsedRealtime() - st.lastPositionUpdateTime) * st.playbackSpeed).toLong()
                        } else 0L
                        val curPos = (st.position + elapsedSinceUpdate).coerceIn(0L, dur)
                        val rem = (dur - curPos).coerceAtLeast(0L)
                        expandedMediaSeekRow?.visibility = View.VISIBLE
                        expandedMediaSeekBar?.setProgressState(((curPos * 100L) / dur).toInt(), 100, Color.WHITE)
                        expandedMediaTimeElapsed?.text = formatDurationMs(curPos)
                        expandedMediaTimeLeft?.text = "-" + formatDurationMs(rem)
                        updatedFromSession = true
                    }
                } catch (_: Throwable) {
                }
            }
            if (!updatedFromSession) {
                if (item.progress in 0..item.progressMax) {
                    expandedMediaSeekRow?.visibility = View.VISIBLE
                    expandedMediaSeekBar?.setProgressState(item.progress, item.progressMax, Color.WHITE)
                    expandedMediaTimeElapsed?.text = "01:42"
                    expandedMediaTimeLeft?.text = "-02:18"
                } else {
                    expandedMediaSeekRow?.visibility = View.GONE
                }
            }
        }
    }

    private fun rebuildStandardActionButtons(item: IslandItem, maskSensitive: Boolean) {
        val row = expandedStdActions ?: return
        row.removeAllViews()
        val acts = if (maskSensitive) emptyList() else item.actions
        val entries = ArrayList<Pair<String, () -> Unit>>(3)
        for (act in acts) {
            if (entries.size < 2) {
                entries.add(act.label to { handleActionClick(item, act) })
            }
        }
        if (item.contentIntent != null && item.moduleType != ModuleType.MEDIA && entries.size < 3) {
            entries.add("打开" to { launchPrimaryIntent() })
        }
        if ((item.expiresAtMs > 0L || item.moduleType == ModuleType.PREVIEW) && entries.size < 3) {
            entries.add("收起" to { stateManager.remove(item.id) })
        }

        if (entries.isEmpty()) {
            row.visibility = View.GONE
            return
        }
        row.visibility = View.VISIBLE
        entries.forEachIndexed { idx, (label, action) ->
            row.addView(
                makeActionPill(label, weighted = true, hasLeftGap = idx > 0, onClick = action),
            )
        }
    }

    private fun makeActionPill(
        label: String,
        weighted: Boolean,
        hasLeftGap: Boolean = true,
        onClick: () -> Unit,
    ): TextView {
        return TextView(context).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpF(19f)
                setColor(0x26FFFFFF)
            }
            val lp = if (weighted) {
                LinearLayout.LayoutParams(0, dp(38), 1f)
            } else {
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(38))
            }.apply {
                if (hasLeftGap) marginStart = dp(10)
            }
            layoutParams = lp
            setOnClickListener {
                triggerHaptic(this)
                onClick()
            }
        }
    }

    private fun handleActionClick(item: IslandItem, act: IslandAction) {
        if (act.pendingIntent != null) {
            try {
                act.pendingIntent.send()
            } catch (_: Throwable) {
            }
            setExpanded(false)
            return
        }
        val mc = item.mediaController ?: return
        try {
            when (act.actionTag) {
                MediaModule.ACTION_PREV -> mc.transportControls.skipToPrevious()
                MediaModule.ACTION_PLAY_PAUSE -> {
                    if (item.isPlaying) mc.transportControls.pause() else mc.transportControls.play()
                }
                MediaModule.ACTION_NEXT -> mc.transportControls.skipToNext()
            }
        } catch (_: Throwable) {
        }
    }

    private fun launchPrimaryIntent() {
        val pi = currentPrimary?.contentIntent ?: return
        try {
            pi.send()
        } catch (_: Throwable) {
        }
        setExpanded(false)
    }

    private fun setExpanded(expand: Boolean) {
        if (expanded == expand) return
        expanded = expand
        val item = currentPrimary
        if (item != null) {
            if (item.chronometerBaseElapsedMs > 0L || (expand && item.moduleType == ModuleType.MEDIA && item.isPlaying)) {
                scheduleLiveTickIfNeeded(item)
            }
            recomputeTargets(immediate = false, isConfigRefresh = false)
        }
    }

    private fun startSwipeDismiss(item: IslandItem, dx: Float, vx: Float) {
        val screenW = context.resources.displayMetrics.widthPixels.toFloat()
        val direction = if (abs(vx) > 200f) (if (vx > 0f) 1f else -1f) else (if (dx > 0f) 1f else -1f)
        val remaining = (screenW - abs(springDragX.value)).coerceAtLeast(dpF(60f))
        val vel = abs(vx).coerceAtLeast(800f)
        val durationSec = (remaining / vel).coerceIn(0.14f, 0.34f)

        ensureAnimationWindowEnvelope()
        val startOffset = springDragX.value
        springDragX.snapTo(0f)
        springDragY.snapTo(0f)
        trackSwipeX.snapTo(startOffset)
        trackSwipeAlpha.snapTo(1f)
        swipeDismissPendingId = item.id

        trackSwipeX.animateTo(direction * screenW, durationSec, CurveType.FAST_OUT_SLOW_IN)
        trackSwipeAlpha.animateTo(0f, durationSec * 0.9f, CurveType.FAST_OUT_SLOW_IN)
        startChoreographer()
    }

    private fun computeGeometry(item: IslandItem?, showSecondary: Boolean): GeometrySnapshot {
        val screenW = context.resources.displayMetrics.widthPixels
        val cutoutExtra = if (config.cutoutPreset == 1) 0 else dp(config.cutoutAvoidDp)
        val pillW = (dp(config.pillWidthDp) + cutoutExtra).coerceAtMost(screenW - dp(16))
        val pillH = dp(config.pillHeightDp)
        val rawPillX = when (config.cutoutPreset) {
            0 -> dp(12) + dp(config.offsetXdp)
            2 -> screenW - dp(12) - pillW + dp(config.offsetXdp)
            else -> (screenW - pillW) / 2 + dp(config.offsetXdp)
        }
        val pillX = rawPillX.coerceIn(dp(4), (screenW - pillW - dp(4)).coerceAtLeast(dp(4)))
        val pillY = dp(config.offsetYdp)

        // Punch-hole camera anchor so idle -> triggered grows organically from the cutout
        val dotW = (pillH * 0.65f).coerceAtLeast(dpF(18f))
        val dotH = (pillH * 0.72f).coerceAtLeast(dpF(18f))
        val dotX = when (config.cutoutPreset) {
            0 -> pillX.toFloat()
            2 -> pillX + pillW - dotW
            else -> pillX + (pillW - dotW) * 0.5f
        }
        val dotY = pillY + (pillH - dotH) * 0.5f

        val secSize = pillH
        val secGap = dp(8)
        val secX = if (config.cutoutPreset == 2) {
            (pillX - secGap - secSize).coerceIn(dp(4), (screenW - secSize - dp(4)).coerceAtLeast(dp(4)))
        } else {
            val rightCandidate = pillX + pillW + secGap
            if (rightCandidate + secSize <= screenW - dp(4)) {
                rightCandidate
            } else {
                (pillX - secGap - secSize).coerceAtLeast(dp(4))
            }
        }
        val secTuckedX = if (secX < pillX) pillX.toFloat() else (pillX + pillW - secSize).toFloat()

        val expW = minOf(dp(348), screenW - dp(20))
        val expH = when {
            item == null -> dp(96)
            item.moduleType == ModuleType.MEDIA -> dp(if (config.mediaShowProgress) 156 else 132)
            item.compactLayoutStyle == CompactStyle.CALL -> dp(82)
            else -> {
                val hasProgress = item.progress in 0..item.progressMax
                val hasActions = item.actions.isNotEmpty() || item.expiresAtMs > 0L || item.contentIntent != null
                dp(
                    96 +
                        (if (hasProgress) 18 else 0) +
                        (if (hasActions) 50 else 0),
                )
            }
        }
        val expR = if (item?.compactLayoutStyle == CompactStyle.CALL) {
            dpF(41f)
        } else {
            dpF(config.expandedRadiusDp.toFloat())
        }
        val pillCenterX = pillX + pillW / 2
        val expMargin = dp(10) + dp(config.cutoutAvoidDp)
        val expXMin = if (config.cutoutPreset == 0) expMargin else dp(10)
        val expXMax = if (config.cutoutPreset == 2) {
            (screenW - expW - expMargin).coerceAtLeast(expXMin)
        } else {
            (screenW - expW - dp(10)).coerceAtLeast(expXMin)
        }
        val expX = (pillCenterX - expW / 2).coerceIn(expXMin, expXMax)
        val expY = pillY

        val overshootPad = dp(28)
        val includeSecInEnvelope = showSecondary || trackSecondaryAlpha.value > 0.01f
        val minContentX = if (includeSecInEnvelope) minOf(pillX, expX, secX) else minOf(pillX, expX)
        val maxContentR = if (includeSecInEnvelope) maxOf(pillX + pillW, expX + expW, secX + secSize) else maxOf(pillX + pillW, expX + expW)

        val envX = (minContentX - overshootPad).coerceAtLeast(0)
        val envR = (maxContentR + overshootPad).coerceAtMost(screenW)
        val envY = (pillY - dp(4)).coerceAtLeast(0)
        val envW = (envR - envX).coerceAtLeast(pillW)
        val envH = maxOf(pillH, expH) + dp(28)

        val sCompactMinX = if (showSecondary) minOf(pillX, secX) else pillX
        val sCompactMaxR = if (showSecondary) maxOf(pillX + pillW, secX + secSize) else pillX + pillW
        val sCompactW = (sCompactMaxR - sCompactMinX).coerceAtLeast(pillW)

        return GeometrySnapshot(
            screenW = screenW,
            pillX = pillX,
            pillY = pillY,
            pillW = pillW,
            pillH = pillH,
            dotX = dotX,
            dotY = dotY,
            dotW = dotW,
            dotH = dotH,
            secSize = secSize,
            secX = secX,
            secTuckedX = secTuckedX,
            expX = expX,
            expY = expY,
            expW = expW,
            expH = expH,
            expR = expR,
            animEnvX = envX,
            animEnvY = envY,
            animEnvW = envW,
            animEnvH = envH,
            settledCompactX = sCompactMinX,
            settledCompactY = pillY,
            settledCompactW = sCompactW,
            settledCompactH = pillH,
        )
    }

    private fun recomputeTargets(
        immediate: Boolean,
        isConfigRefresh: Boolean,
        forceEntranceTransition: Boolean = false,
    ) {
        ensureViewsCreated()
        val item = currentPrimary ?: return
        val showSecondary = currentSecondary != null && !expanded
        val g = computeGeometry(item, showSecondary)
        latestGeom = g

        val targetX = (if (expanded) g.expX else g.pillX).toFloat()
        val targetY = (if (expanded) g.expY else g.pillY).toFloat()
        val targetW = (if (expanded) g.expW else g.pillW).toFloat()
        val targetH = (if (expanded) g.expH else g.pillH).toFloat()
        val targetR = if (expanded) g.expR else g.pillH * 0.5f

        val snap = immediate || isReducedMotion()
        val wasAttached = windowAttached
        val expandedChanged = lastExpanded != expanded
        lastExpanded = expanded

        val preset = config.springPreset // 0=Fast/No-overshoot, 1=dynamicSpot Standard, 2=Playful bouncy

        if (!wasAttached) {
            trackX.snapTo(g.dotX)
            trackY.snapTo(g.dotY)
            trackW.snapTo(g.dotW)
            trackH.snapTo(g.dotH)
            trackR.snapTo(g.dotH * 0.5f)
            trackCapsuleAlpha.snapTo(if (snap) 1f else 0f)
            trackCompactAlpha.snapTo(if (snap || expanded) (if (snap && !expanded) 1f else 0f) else 0f)
            trackExpandedAlpha.snapTo(if (snap && expanded) 1f else 0f)
            trackSecondarySlide.snapTo(0f)
            trackSecondaryAlpha.snapTo(0f)
            springPress.snapTo(1f)
            springDragX.snapTo(0f)
            springDragY.snapTo(0f)

            attachWindow(
                x = if (snap && !expanded) g.settledCompactX else g.animEnvX,
                y = if (snap && !expanded) g.settledCompactY else g.animEnvY,
                w = if (snap && !expanded) g.settledCompactW else g.animEnvW,
                h = if (snap && !expanded) g.settledCompactH else g.animEnvH,
                animMode = !snap || expanded,
            )
        } else {
            ensureAnimationWindowEnvelope()
        }

        if (snap) {
            trackX.snapTo(targetX)
            trackY.snapTo(targetY)
            trackW.snapTo(targetW)
            trackH.snapTo(targetH)
            trackR.snapTo(targetR)
            trackCapsuleAlpha.snapTo(1f)
            trackCompactAlpha.snapTo(if (expanded) 0f else 1f)
            trackExpandedAlpha.snapTo(if (expanded) 1f else 0f)
            trackSecondarySlide.snapTo(if (showSecondary) 1f else 0f)
            trackSecondaryAlpha.snapTo(if (showSecondary) 1f else 0f)
            applyCurrentGeometryToViews()
            onAnimationsSettled()
            return
        }

        if (!wasAttached || forceEntranceTransition) {
            // Exact dynamicSpot U(): idle cutout dot -> pill expansion with OvershootInterpolator
            val enterSec = when (preset) {
                0 -> 0.35f
                2 -> 0.56f
                else -> 0.50f
            }
            val baseTension = (1.5f - (g.pillW.toFloat() / g.screenW.toFloat())).coerceIn(0.85f, 1.35f)
            val enterCurve = if (preset == 0) CurveType.FAST_OUT_SLOW_IN else CurveType.OVERSHOOT_ENTER
            val tension = if (preset == 2) baseTension * 1.25f else baseTension

            trackX.animateTo(targetX, enterSec, enterCurve, param1 = tension)
            trackY.animateTo(targetY, enterSec, enterCurve, param1 = tension)
            trackW.animateTo(targetW, enterSec, enterCurve, param1 = tension)
            trackH.animateTo(targetH, enterSec, enterCurve, param1 = tension)
            trackR.animateTo(targetR, enterSec, enterCurve, param1 = tension)
            trackCapsuleAlpha.animateTo(1f, 0.12f, CurveType.FAST_OUT_SLOW_IN)
            if (expanded) {
                trackCompactAlpha.animateTo(0f, 0.12f, CurveType.FAST_OUT_SLOW_IN)
                trackExpandedAlpha.animateTo(1f, 0.28f, CurveType.FAST_OUT_SLOW_IN, delaySec = 0.08f)
            } else {
                trackCompactAlpha.animateTo(1f, 0.25f, CurveType.FAST_OUT_SLOW_IN)
                trackExpandedAlpha.animateTo(0f, 0.12f, CurveType.FAST_OUT_SLOW_IN)
            }
        } else if (expandedChanged && expanded) {
            // Exact dynamicSpot o()/q1()/Z0(): damped harmonic expansion + X stagger
            val expandSec = when (preset) {
                0 -> 0.45f
                2 -> 0.72f
                else -> 0.65f
            }
            val (amp, freq) = when (preset) {
                0 -> 0.85f to 0.20f
                2 -> 0.55f to 0.48f
                else -> 0.68f to 0.38f
            }
            val (ampX, freqX) = if (preset == 0) 0.85f to 0.20f else 0.60f to 0.40f
            trackW.animateTo(targetW, expandSec, CurveType.DAMPED_EXPAND, param1 = amp, param2 = freq)
            trackH.animateTo(targetH, expandSec, CurveType.DAMPED_EXPAND, param1 = amp, param2 = freq)
            trackR.animateTo(targetR, expandSec, CurveType.DAMPED_EXPAND, param1 = amp, param2 = freq)
            trackY.animateTo(targetY, expandSec, CurveType.DAMPED_EXPAND, param1 = amp, param2 = freq)
            trackX.animateTo(targetX, expandSec, CurveType.DAMPED_EXPAND_X, param1 = ampX, param2 = freqX)
            trackCapsuleAlpha.animateTo(1f, 0.12f, CurveType.FAST_OUT_SLOW_IN)
            trackCompactAlpha.animateTo(0f, 0.15f, CurveType.FAST_OUT_SLOW_IN)
            trackExpandedAlpha.animateTo(1f, expandSec * 0.5f, CurveType.FAST_OUT_SLOW_IN, delaySec = 0.06f)
        } else if (expandedChanged && !expanded) {
            // Exact dynamicSpot m()/o1()/u(): cubicBezier(0.28, 1.18, 0.45, 1.0) collapse
            val collapseSec = when (preset) {
                0 -> 0.38f
                2 -> 0.60f
                else -> 0.56f
            }
            val collapseCurve = if (preset == 0) CurveType.FAST_OUT_SLOW_IN else CurveType.BEZIER_COLLAPSE
            trackX.animateTo(targetX, collapseSec, collapseCurve)
            trackY.animateTo(targetY, collapseSec, collapseCurve)
            trackW.animateTo(targetW, collapseSec, collapseCurve)
            trackH.animateTo(targetH, collapseSec, collapseCurve)
            trackR.animateTo(targetR, collapseSec, collapseCurve)
            trackCapsuleAlpha.animateTo(1f, 0.12f, CurveType.FAST_OUT_SLOW_IN)
            trackExpandedAlpha.animateTo(0f, 0.18f, CurveType.FAST_OUT_SLOW_IN)
            trackCompactAlpha.animateTo(1f, 0.24f, CurveType.FAST_OUT_SLOW_IN, delaySec = 0.10f)
        } else {
            // Item switched or geometry slider dragged while visible
            val morphSec = if (isConfigRefresh) 0.26f else 0.34f
            trackX.animateTo(targetX, morphSec, CurveType.FAST_OUT_SLOW_IN)
            trackY.animateTo(targetY, morphSec, CurveType.FAST_OUT_SLOW_IN)
            trackW.animateTo(targetW, morphSec, CurveType.FAST_OUT_SLOW_IN)
            trackH.animateTo(targetH, morphSec, CurveType.FAST_OUT_SLOW_IN)
            trackR.animateTo(targetR, morphSec, CurveType.FAST_OUT_SLOW_IN)
            trackCapsuleAlpha.animateTo(1f, 0.15f, CurveType.FAST_OUT_SLOW_IN)
            trackCompactAlpha.animateTo(if (expanded) 0f else 1f, 0.18f, CurveType.FAST_OUT_SLOW_IN)
            trackExpandedAlpha.animateTo(if (expanded) 1f else 0f, 0.18f, CurveType.FAST_OUT_SLOW_IN)
        }

        // Secondary bubble slide animation (dynamicSpot F1 / D1)
        if (showSecondary) {
            val secDelay = if (!wasAttached) 0.22f else 0f
            val secCurve = if (preset == 0) CurveType.FAST_OUT_SLOW_IN else CurveType.OVERSHOOT_ENTER
            trackSecondarySlide.animateTo(1f, 0.35f, secCurve, param1 = 1.22f, delaySec = secDelay)
            trackSecondaryAlpha.animateTo(1f, 0.175f, CurveType.FAST_OUT_SLOW_IN, delaySec = secDelay + 0.06f)
        } else {
            trackSecondarySlide.animateTo(0f, 0.30f, CurveType.FAST_OUT_SLOW_IN)
            trackSecondaryAlpha.animateTo(0f, 0.18f, CurveType.FAST_OUT_SLOW_IN)
        }

        startChoreographer()
    }

    private fun animateHide() {
        val snap = isReducedMotion()
        if (snap) {
            hiding = false
            removeWindowImmediate()
            return
        }
        hiding = true
        val g = computeGeometry(currentPrimary, showSecondary = false)
        latestGeom = g
        ensureAnimationWindowEnvelope()

        val hideSec = if (config.springPreset == 0) 0.28f else 0.40f
        trackCompactAlpha.animateTo(0f, 0.18f, CurveType.FAST_OUT_SLOW_IN)
        trackExpandedAlpha.animateTo(0f, 0.18f, CurveType.FAST_OUT_SLOW_IN)
        trackSecondarySlide.animateTo(0f, 0.25f, CurveType.FAST_OUT_SLOW_IN)
        trackSecondaryAlpha.animateTo(0f, 0.15f, CurveType.FAST_OUT_SLOW_IN)

        trackX.animateTo(g.dotX, hideSec, CurveType.ACCEL_DECEL_HIDE)
        trackY.animateTo(g.dotY, hideSec, CurveType.ACCEL_DECEL_HIDE)
        trackW.animateTo(g.dotW, hideSec, CurveType.ACCEL_DECEL_HIDE)
        trackH.animateTo(g.dotH, hideSec, CurveType.ACCEL_DECEL_HIDE)
        trackR.animateTo(g.dotH * 0.5f, hideSec, CurveType.ACCEL_DECEL_HIDE)
        trackCapsuleAlpha.animateTo(
            0f,
            durationSec = hideSec * 0.42f,
            curve = CurveType.FAST_OUT_SLOW_IN,
            delaySec = hideSec * 0.58f,
        )
        startChoreographer()
    }

    private fun ensureAnimationWindowEnvelope() {
        val lp = winParams ?: return
        val rf = rootFrame ?: return
        if (!windowAttached) return
        val g = latestGeom
        if (!animatingOrExpandedMode ||
            lp.x != g.animEnvX || lp.y != g.animEnvY ||
            lp.width != g.animEnvW || lp.height != g.animEnvH
        ) {
            animatingOrExpandedMode = true
            lp.x = g.animEnvX
            lp.y = g.animEnvY
            lp.width = g.animEnvW
            lp.height = g.animEnvH
            try {
                windowManager.updateViewLayout(rf, lp)
            } catch (_: Throwable) {
            }
        }
    }

    private fun shrinkWindowToCompactIfSettled() {
        val lp = winParams ?: return
        val rf = rootFrame ?: return
        if (!windowAttached || expanded || hiding || currentPrimary == null) return
        val g = computeGeometry(currentPrimary, showSecondary = currentSecondary != null)
        latestGeom = g
        animatingOrExpandedMode = false
        lp.x = g.settledCompactX
        lp.y = g.settledCompactY
        lp.width = g.settledCompactW
        lp.height = g.settledCompactH
        try {
            windowManager.updateViewLayout(rf, lp)
        } catch (_: Throwable) {
        }
        applyCurrentGeometryToViews()
    }

    private fun onAnimationsSettled() {
        val pendingDismiss = swipeDismissPendingId
        if (pendingDismiss != null) {
            swipeDismissPendingId = null
            trackSwipeX.snapTo(0f)
            trackSwipeAlpha.snapTo(1f)
            stateManager.remove(pendingDismiss)
            return
        }
        if (hiding || currentPrimary == null || !config.enabled || trackCapsuleAlpha.value <= 0.02f) {
            hiding = false
            removeWindowImmediate()
            return
        }
        if (!expanded) {
            shrinkWindowToCompactIfSettled()
        }
    }

    private fun applyCurrentGeometryToViews() {
        val cap = capsuleFrame ?: return
        val lp = winParams ?: return
        val rf = rootFrame ?: return
        if (rf.visibility != View.VISIBLE) rf.visibility = View.VISIBLE

        val g = latestGeom
        val originX = lp.x.toFloat()
        val originY = lp.y.toFloat()

        // 1. Secondary Bubble (rendered underneath capsuleFrame)
        val secFrame = secondaryFrame
        if (secFrame != null) {
            val secAlpha = (trackSecondaryAlpha.value * trackCapsuleAlpha.value).coerceIn(0f, 1f)
            if (secAlpha > 0.01f && !expanded) {
                if (secFrame.visibility != View.VISIBLE) secFrame.visibility = View.VISIBLE
                val secLp = secFrame.layoutParams as FrameLayout.LayoutParams
                if (secLp.width != g.secSize || secLp.height != g.secSize) {
                    secLp.width = g.secSize
                    secLp.height = g.secSize
                    secFrame.layoutParams = secLp
                }
                val secCurX = g.secTuckedX + (g.secX - g.secTuckedX) * trackSecondarySlide.value
                secFrame.translationX = secCurX - originX
                secFrame.translationY = g.pillY - originY + (g.pillH - g.secSize) * 0.5f
                secFrame.alpha = secAlpha
                secondaryBg?.update(
                    cornerRadiusPx = g.secSize * 0.5f,
                    glassyStyle = config.capsuleStyle == 1,
                    accentColor = currentSecondary?.accentColor ?: 0xFF60A5FA.toInt(),
                    density = density,
                )
            } else if (secFrame.visibility != View.GONE) {
                secFrame.visibility = View.GONE
            }
        }

        // 2. Primary Capsule
        val cw = trackW.value.roundToInt().coerceAtLeast(dp(16))
        val ch = trackH.value.roundToInt().coerceAtLeast(dp(16))
        val capLp = cap.layoutParams as FrameLayout.LayoutParams
        if (capLp.width != cw || capLp.height != ch) {
            capLp.width = cw
            capLp.height = ch
            cap.layoutParams = capLp
        }

        cap.translationX = (trackX.value - originX) + springDragX.value + trackSwipeX.value
        cap.translationY = (trackY.value - originY) + springDragY.value
        cap.scaleX = springPress.value
        cap.scaleY = springPress.value
        cap.alpha = (trackCapsuleAlpha.value * trackSwipeAlpha.value).coerceIn(0f, 1f)

        val itemAccent = currentPrimary?.accentColor ?: 0xFF60A5FA.toInt()
        capsuleBg?.update(
            cornerRadiusPx = trackR.value,
            glassyStyle = config.capsuleStyle == 1,
            accentColor = itemAccent,
            density = density,
        )

        // 3. Compact vs Expanded internal cross-fade
        val cAlpha = trackCompactAlpha.value.coerceIn(0f, 1f)
        val eAlpha = trackExpandedAlpha.value.coerceIn(0f, 1f)
        compactRow?.alpha = cAlpha
        compactRow?.visibility = if (cAlpha > 0.01f) View.VISIBLE else View.GONE
        expandedCol?.alpha = eAlpha
        expandedCol?.visibility = if (eAlpha > 0.01f) View.VISIBLE else View.GONE
    }

    private fun playIconFlipAnimation(view: IslandIconView, isCompact: Boolean, swapAtHalfway: () -> Unit) {
        val prev = if (isCompact) compactFlipAnimator else expandedFlipAnimator
        prev?.cancel()
        view.rotationY = 0f
        var swapped = false
        val anim = ValueAnimator.ofFloat(0f, 180f).apply {
            duration = 250L
            addUpdateListener { va ->
                val v = va.animatedValue as Float
                if (v < 90f) {
                    view.rotationY = v
                } else {
                    if (!swapped) {
                        swapped = true
                        swapAtHalfway()
                    }
                    view.rotationY = -(180f - v)
                }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    view.rotationY = 0f
                }

                override fun onAnimationCancel(animation: Animator) {
                    if (!swapped) {
                        swapped = true
                        swapAtHalfway()
                    }
                    view.rotationY = 0f
                }
            })
        }
        if (isCompact) compactFlipAnimator = anim else expandedFlipAnimator = anim
        anim.start()
    }

    private fun playRingerShakeAnimation() {
        val icon = compactLeftIcon ?: return
        ringerShakeAnimator?.cancel()
        icon.translationX = 0f
        val anim = ObjectAnimator.ofFloat(icon, View.TRANSLATION_X, 0f, dpF(2.5f)).apply {
            startDelay = 240L
            duration = 250L
            interpolator = CycleInterpolator(1f)
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    icon.translationX = 0f
                }

                override fun onAnimationCancel(animation: Animator) {
                    icon.translationX = 0f
                }
            })
        }
        ringerShakeAnimator = anim
        anim.start()
    }

    private fun cancelMicroAnimators() {
        compactFlipAnimator?.cancel()
        expandedFlipAnimator?.cancel()
        ringerShakeAnimator?.cancel()
    }

    private fun attachWindow(x: Int, y: Int, w: Int, h: Int, animMode: Boolean) {
        val rf = rootFrame ?: return
        if (windowAttached) return

        val candidateTypes = intArrayOf(
            2024, // TYPE_NAVIGATION_BAR_PANEL (SystemUI top-layer priority)
            2010, // TYPE_SYSTEM_ERROR
            2006, // TYPE_SYSTEM_OVERLAY
            2038, // TYPE_APPLICATION_OVERLAY
        )
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH

        animatingOrExpandedMode = animMode

        for (winType in candidateTypes) {
            val lp = WindowManager.LayoutParams(w, h, winType, flags, PixelFormat.TRANSLUCENT).apply {
                gravity = Gravity.TOP or Gravity.START
                this.x = x
                this.y = y
                title = "AtollUI"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            try {
                windowManager.addView(rf, lp)
                winParams = lp
                windowAttached = true
                applyCurrentGeometryToViews()
                return
            } catch (_: Throwable) {
            }
        }
    }

    private fun removeWindowImmediate() {
        stopChoreographer()
        cancelMicroAnimators()
        val rf = rootFrame
        if (windowAttached && rf != null) {
            try {
                windowManager.removeViewImmediate(rf)
            } catch (_: Throwable) {
                try {
                    windowManager.removeView(rf)
                } catch (_: Throwable) {
                }
            }
        }
        windowAttached = false
        animatingOrExpandedMode = false
        winParams = null
        lastBoundId = null
        lastBoundUpdatedMs = -1L
        lastMediaTrackTitle = null
    }

    private fun startChoreographer() {
        if (!windowAttached || !screenOn) return
        if (!choreographerRunning) {
            choreographerRunning = true
            lastFrameNs = 0L
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    private fun stopChoreographer() {
        if (choreographerRunning) {
            choreographerRunning = false
            lastFrameNs = 0L
            try {
                Choreographer.getInstance().removeFrameCallback(frameCallback)
            } catch (_: Throwable) {
            }
        }
    }

    private fun triggerHaptic(view: View) {
        if (config.hapticFeedback) {
            try {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            } catch (_: Throwable) {
            }
        }
    }

    private fun formatChronometer(baseElapsedMs: Long, isCountDown: Boolean): String {
        val now = SystemClock.elapsedRealtime()
        val diffMs = if (isCountDown) (baseElapsedMs - now).coerceAtLeast(0L) else (now - baseElapsedMs).coerceAtLeast(0L)
        return formatDurationMs(diffMs)
    }

    private fun formatDurationMs(diffMs: Long): String {
        val totalSec = diffMs / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
    }

    private fun dp(v: Int): Int = (v * density).roundToInt()
    private fun dpF(v: Float): Float = v * density

    private data class GeometrySnapshot(
        val screenW: Int = 1080,
        val pillX: Int = 0,
        val pillY: Int = 0,
        val pillW: Int = 0,
        val pillH: Int = 0,
        val dotX: Float = 0f,
        val dotY: Float = 0f,
        val dotW: Float = 0f,
        val dotH: Float = 0f,
        val secSize: Int = 0,
        val secX: Int = 0,
        val secTuckedX: Float = 0f,
        val expX: Int = 0,
        val expY: Int = 0,
        val expW: Int = 0,
        val expH: Int = 0,
        val expR: Float = 0f,
        val animEnvX: Int = 0,
        val animEnvY: Int = 0,
        val animEnvW: Int = 0,
        val animEnvH: Int = 0,
        val settledCompactX: Int = 0,
        val settledCompactY: Int = 0,
        val settledCompactW: Int = 0,
        val settledCompactH: Int = 0,
    )
}
