package io.github.atollui.island.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Region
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
import android.view.ViewTreeObserver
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
import io.github.atollui.island.modules.ChargingPowerReader
import io.github.atollui.island.modules.MediaModule
import io.github.atollui.island.physics.CurveType
import io.github.atollui.island.physics.MorphTrack
import io.github.atollui.island.physics.SpringFloat
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Proxy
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
    private var lockscreenSuppressed = false
    private var alignPreviewMode = false
    private var alignPreviewExpanded = false
    private var currentForegroundPkg: String? = null
    private var shadeExpanded = false
    private var shadeExpandedAtMs = 0L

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
    private var sharedIconIsWideBadge = false
    private var sharedIconIsMedia = false

    // Interruptible geometry & morph tracks
    private val trackX = MorphTrack()
    private val trackY = MorphTrack()
    private val trackW = MorphTrack()
    private val trackH = MorphTrack()
    private val trackR = MorphTrack()
    private val trackMorphProgress = MorphTrack(0f) // 0f=compact, 1f=expanded (drives single shared icon)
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

    // Single shared main icon (translates and scales smoothly between compact & expanded)
    private var sharedMainIcon: IslandIconView? = null

    // Compact UI elements
    private var compactRow: LinearLayout? = null
    private var compactIconSlot: View? = null
    private var compactLeftText: TextView? = null
    private var compactSpacer: View? = null
    private var compactRightText: TextView? = null
    private var compactRightIcon: IslandIconView? = null
    private var compactWave: WaveformView? = null

    // Expanded container & 3 sub-cards
    private var expandedCol: FrameLayout? = null

    // Standard / System / Live expanded card
    private var expandedStdGroup: LinearLayout? = null
    private var expandedStdIconSlot: View? = null
    private var expandedAppHeader: TextView? = null
    private var expandedTitle: TextView? = null
    private var expandedSubtitle: TextView? = null
    private var expandedMetaBadge: TextView? = null
    private var expandedStdProgress: CapsuleProgressView? = null
    private var expandedStdActions: LinearLayout? = null

    // Media expanded card
    private var expandedMediaGroup: LinearLayout? = null
    private var expandedMediaIconSlot: View? = null
    private var expandedMediaTitle: TextView? = null
    private var expandedMediaArtist: TextView? = null
    private var expandedMediaWave: WaveformView? = null
    private var expandedMediaSeekRow: LinearLayout? = null
    private var expandedMediaTimeElapsed: TextView? = null
    private var expandedMediaSeekBar: CapsuleProgressView? = null
    private var expandedMediaTimeLeft: TextView? = null
    private var expandedMediaControls: LinearLayout? = null

    // Call expanded card
    private var expandedCallGroup: LinearLayout? = null
    private var expandedCallIconSlot: View? = null
    private var expandedCallTime: TextView? = null
    private var expandedCallTitle: TextView? = null
    private var expandedCallActions: LinearLayout? = null

    private var iconFlipAnimator: ValueAnimator? = null
    private var ringerShakeAnimator: Animator? = null

    private var winParams: WindowManager.LayoutParams? = null
    private var committedWinX: Int = 0
    private var committedWinY: Int = 0
    private var internalInsetsHooked = false
    private var internalInsetsListenerObj: Any? = null
    private var internalInsetsSetTouchableMethod: Method? = null
    private var internalInsetsTouchableRegionField: Field? = null

    private val autoExpandRunnable = Runnable {
        val item = currentPrimary
        if (item != null && item.autoExpand && !expanded && !alignPreviewMode && !isSuppressed(item) && screenOn && !landscapeHidden) {
            setExpanded(true)
        }
    }

    private val expiryRunnable: Runnable = object : Runnable {
        override fun run() {
            if (expanded && currentPrimary?.liveChargingPower == true) {
                mainHandler.postDelayed(this, 1500L)
                return
            }
            val next = stateManager.purgeExpired(System.currentTimeMillis())
            scheduleNextExpiry(next)
        }
    }

    private val liveTickRunnable = object : Runnable {
        override fun run() {
            val item = currentPrimary
            if (screenOn && !landscapeHidden && windowAttached && item != null && !isSuppressed(item)) {
                updateDynamicTextAndProgress(item)
                if (item.chronometerBaseElapsedMs > 0L ||
                    (expanded && item.moduleType == ModuleType.MEDIA && item.isPlaying) ||
                    (expanded && item.liveChargingPower)
                ) {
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
                trackMorphProgress.step(dtSec) or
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

    fun setAlignPreviewMode(active: Boolean, expandPreview: Boolean = false) {
        val targetExpanded = active && expandPreview
        if (alignPreviewMode == active && alignPreviewExpanded == targetExpanded && (!active || expanded == targetExpanded)) return
        alignPreviewMode = active
        alignPreviewExpanded = targetExpanded
        if (active) {
            expanded = targetExpanded
            if (!windowAttached) return
            recomputeTargets(immediate = false, isConfigRefresh = false)
        } else {
            if (expanded) {
                expanded = false
                lastExpanded = false
            }
            if (!windowAttached) return
            val g = computeGeometry(currentPrimary, showSecondary = currentSecondary != null && !expanded)
            latestGeom = g
            applyCurrentGeometryToViews()
            if (!choreographerRunning && !hiding) {
                shrinkWindowToCompactIfSettled()
            }
        }
    }

    fun updateForegroundPackage(pkg: String?) {
        if (currentForegroundPkg == pkg) return
        currentForegroundPkg = pkg
        reevaluateSuppression()
    }

    fun updateShadeState(isExpanded: Boolean) {
        if (shadeExpanded == isExpanded) return
        shadeExpanded = isExpanded
        if (isExpanded) {
            shadeExpandedAtMs = System.currentTimeMillis()
        }
        reevaluateSuppression()
    }

    private fun isSuppressed(item: IslandItem?): Boolean {
        if (item == null) return true
        if (alignPreviewMode || item.moduleType == ModuleType.PREVIEW) return false
        if (config.autoHideInForegroundApp && !item.packageName.isNullOrBlank() && item.packageName == currentForegroundPkg) {
            return true
        }
        if (config.hideOnNotificationShade && shadeExpanded && item.updatedAtMs < shadeExpandedAtMs) {
            return true
        }
        return false
    }

    private fun reevaluateSuppression() {
        val item = currentPrimary
        if (item == null || !config.enabled || !screenOn || landscapeHidden || lockscreenSuppressed) return
        if (isSuppressed(item)) {
            mainHandler.removeCallbacks(autoExpandRunnable)
            mainHandler.removeCallbacks(liveTickRunnable)
            if (expanded) {
                expanded = false
                lastExpanded = false
            }
            if (windowAttached && !hiding) {
                animateHide()
            }
        } else {
            val wasHidden = !windowAttached || hiding
            if (wasHidden) {
                hiding = false
                bindItemContent(item)
                recomputeTargets(immediate = false, isConfigRefresh = false, forceEntranceTransition = true)
                scheduleLiveTickIfNeeded(item)
            }
        }
    }

    fun updateConfig(newConfig: IslandConfig) {
        this.config = newConfig
        if (!newConfig.enabled) {
            mainHandler.removeCallbacks(autoExpandRunnable)
            expanded = false
            lastExpanded = false
            hiding = false
            removeWindowImmediate()
            return
        }
        applyCutoutAwarePadding()
        val item = currentPrimary
        if (item != null && screenOn && !landscapeHidden && !lockscreenSuppressed) {
            if (isSuppressed(item)) {
                if (windowAttached && !hiding) animateHide()
            } else {
                bindCompactRow(item, resolveDisplayTitle(item))
                recomputeTargets(immediate = alignPreviewMode, isConfigRefresh = true)
            }
        }
    }

    fun updateDisplayState(isScreenOn: Boolean, isLandscapeHidden: Boolean, isLocked: Boolean) {
        val suppress = isLocked && !config.showOnLockscreen
        val prevVisible = this.screenOn && !this.landscapeHidden && !this.lockscreenSuppressed
        this.screenOn = isScreenOn
        this.landscapeHidden = isLandscapeHidden
        this.lockscreenSuppressed = suppress
        val nowVisible = isScreenOn && !isLandscapeHidden && !suppress

        if (!nowVisible) {
            mainHandler.removeCallbacks(autoExpandRunnable)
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
        } else if (!prevVisible && currentPrimary != null && config.enabled && !isSuppressed(currentPrimary)) {
            bindItemContent(currentPrimary!!)
            recomputeTargets(immediate = true, isConfigRefresh = false)
            scheduleLiveTickIfNeeded(currentPrimary!!)
        } else if (isLocked && currentPrimary?.isSensitive == true) {
            bindItemContent(currentPrimary!!)
        }
    }

    fun onActiveStateChanged(primary: IslandItem?, secondary: IslandItem?, count: Int) {
        val prevId = currentPrimary?.id
        val prevUpdated = currentPrimary?.updatedAtMs ?: -1L
        currentPrimary = primary
        currentSecondary = secondary
        currentCount = count

        mainHandler.removeCallbacks(autoExpandRunnable)

        if (primary == null || !config.enabled || isSuppressed(primary)) {
            expanded = false
            lastExpanded = false
            mainHandler.removeCallbacks(liveTickRunnable)
            if (windowAttached) {
                animateHide()
            } else {
                hiding = false
            }
            scheduleNextExpiry(if (primary == null) 0L else stateManager.earliestExpiry())
            return
        }

        val wasHiding = hiding
        hiding = false
        swipeDismissPendingId = null
        trackSwipeX.snapTo(0f)
        trackSwipeAlpha.snapTo(1f)

        val isNewEvent = prevId != primary.id || prevUpdated != primary.updatedAtMs
        if (alignPreviewMode && alignPreviewExpanded) {
            expanded = true
        } else if (prevId != null && prevId != primary.id && expanded) {
            if (primary.moduleType == ModuleType.SYSTEM_STATE || primary.moduleType == ModuleType.PREVIEW) {
                expanded = false
            }
        }

        if (screenOn && !landscapeHidden && !lockscreenSuppressed) {
            bindItemContent(primary)
            recomputeTargets(immediate = false, isConfigRefresh = false, forceEntranceTransition = wasHiding)
            scheduleLiveTickIfNeeded(primary)

            if (isNewEvent && primary.autoExpand && !expanded && !alignPreviewMode) {
                mainHandler.postDelayed(autoExpandRunnable, 240L)
            }
        }
        scheduleNextExpiry(stateManager.earliestExpiry())
    }

    fun destroy() {
        mainHandler.removeCallbacksAndMessages(null)
        cancelMicroAnimators()
        stopChoreographer()
        removeWindowImmediate()
    }

    private fun resolveDisplayTitle(item: IslandItem): String {
        val locked = isScreenLockedProvider()
        return if (locked && item.isSensitive) {
            item.badgeText.ifEmpty { "新通知" }
        } else {
            item.title
        }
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
        if (screenOn && !landscapeHidden && !isSuppressed(item) &&
            (item.chronometerBaseElapsedMs > 0L ||
                (expanded && item.moduleType == ModuleType.MEDIA && item.isPlaying) ||
                (expanded && item.liveChargingPower))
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

        val outer = object : FrameLayout(context) {
            override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
                super.onLayout(changed, left, top, right, bottom)
                val lp = winParams
                if (lp != null && (committedWinX != lp.x || committedWinY != lp.y)) {
                    committedWinX = lp.x
                    committedWinY = lp.y
                    applyCurrentGeometryToViews()
                }
            }
        }.apply {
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
                if (expandedMediaSeekBar?.isScrubbing == true) return false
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
                            ensureAnimationWindowEnvelope()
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
                            ensureAnimationWindowEnvelope()
                        }
                        if (dragging) {
                            // Ultra-subtle edge-only elastic stretch toward finger (anchors opposite edge)
                            if (expanded) {
                                val maxStretchX = dpF(7f)
                                val maxStretchY = dpF(5.5f)
                                springDragX.snapTo(SpringFloat.rubberband(dx, maxStretchX, 0.14f))
                                springDragY.snapTo(SpringFloat.rubberband(dy, maxStretchY, 0.12f))
                            } else {
                                val maxStretchX = dpF(6f)
                                val maxStretchY = dpF(4.5f)
                                springDragX.snapTo(SpringFloat.rubberband(dx, maxStretchX, 0.14f))
                                springDragY.snapTo(SpringFloat.rubberband(dy, maxStretchY, 0.12f))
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
                                val p = currentPrimary
                                if (dx > dpF(60f) || vx > 650f) {
                                    // Right swipe when expanded: dismiss transient item or collapse persistent item
                                    triggerHaptic(this)
                                    if (p != null && (p.expiresAtMs > 0L || p.moduleType == ModuleType.NOTIFICATION || (p.moduleType == ModuleType.PREVIEW && !alignPreviewMode))) {
                                        startSwipeDismiss(p, dx, vx)
                                    } else {
                                        springDragX.velocity = vx
                                        springDragY.velocity = vy
                                        springDragX.setTarget(0f, isReducedMotion())
                                        springDragY.setTarget(0f, isReducedMotion())
                                        setExpanded(false)
                                    }
                                } else if (dy < -dpF(30f) || vy < -650f) {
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
                                val isMedia = p?.moduleType == ModuleType.MEDIA
                                if (isMedia && (abs(dx) > dpF(34f) || abs(vx) > 500f)) {
                                    // Compact music capsule: swipe right -> previous track, swipe left -> next track
                                    triggerHaptic(this)
                                    springDragX.velocity = vx * 0.4f
                                    springDragY.velocity = vy
                                    springDragX.setTarget(0f, isReducedMotion())
                                    springDragY.setTarget(0f, isReducedMotion())
                                    if (dx > 0f) {
                                        dispatchMediaSkip(p!!, next = false)
                                    } else {
                                        dispatchMediaSkip(p!!, next = true)
                                    }
                                } else if (abs(dx) > dpF(40f) || abs(vx) > 550f) {
                                    triggerHaptic(this)
                                    val swipeDismissible = p != null && p.expiresAtMs > 0L && currentCount <= 1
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
                        if (expanded && !(alignPreviewMode && alignPreviewExpanded)) {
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
            if (alignPreviewMode && alignPreviewExpanded) {
                false
            } else if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE ||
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

        // Single shared main icon added above compactRow & expandedCol:
        // stays visible throughout expand/collapse and only translates + scales smoothly.
        val baseSharedSize = dp(SHARED_ICON_BASE_DP)
        val sharedIcon = IslandIconView(context).apply {
            pivotX = 0f
            pivotY = 0f
            setOnClickListener {
                triggerHaptic(this)
                if (!expanded) {
                    setExpanded(true)
                } else {
                    launchPrimaryIntent()
                }
            }
        }
        cap.addView(sharedIcon, FrameLayout.LayoutParams(baseSharedSize, baseSharedSize))
        sharedMainIcon = sharedIcon

        outer.addView(cap, FrameLayout.LayoutParams(dp(config.pillWidthDp), dp(config.pillHeightDp)))

        rootFrame = outer
        capsuleFrame = cap
        applyCutoutAwarePadding()
    }

    private fun dispatchMediaSkip(item: IslandItem, next: Boolean) {
        val mc = item.mediaController ?: return
        try {
            if (next) mc.transportControls.skipToNext() else mc.transportControls.skipToPrevious()
        } catch (_: Throwable) {
        }
    }

    private fun buildCompactLayout(parent: FrameLayout) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(8), 0)
        }
        // Invisible spacer reserving exact space for sharedMainIcon in compact mode
        val iconSlot = View(context).apply {
            visibility = View.INVISIBLE
        }
        val iconSlotLp = LinearLayout.LayoutParams(dp(22), dp(22))

        val leftText = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            includeFontPadding = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            visibility = View.GONE
        }
        val leftTextLp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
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

        row.addView(iconSlot, iconSlotLp)
        row.addView(leftText, leftTextLp)
        row.addView(spacer, spacerLp)
        row.addView(rightText, rightTextLp)
        row.addView(rightIcon, rightIconLp)
        row.addView(wave, waveLp)

        parent.addView(row, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        compactRow = row
        compactIconSlot = iconSlot
        compactLeftText = leftText
        compactSpacer = spacer
        compactRightText = rightText
        compactRightIcon = rightIcon
        compactWave = wave
    }

    /**
     * Applies camera-cutout avoidance padding for Left (0), Center (1), and Right (2) presets.
     */
    private fun applyCutoutAwarePadding() {
        val base = dp(8)
        val avoid = dp(config.cutoutAvoidDp)
        compactRow?.let { row ->
            when (config.cutoutPreset) {
                0 -> row.setPadding(base + avoid, 0, base, 0)
                2 -> row.setPadding(base, 0, base + avoid, 0)
                else -> row.setPadding(base, 0, base, 0)
            }
        }
        updateCompactSpacerLayout()
        val expTop = expandedTopPaddingPx()
        expandedStdGroup?.setPadding(dp(16), expTop, dp(16), dp(14))
        expandedMediaGroup?.setPadding(dp(16), expTop, dp(16), dp(14))
        expandedCallGroup?.setPadding(dp(14), expTop, dp(14), dp(14))
    }

    private fun updateCompactSpacerLayout() {
        val sp = compactSpacer ?: return
        val lp = sp.layoutParams as? LinearLayout.LayoutParams
        val avoid = dp(config.cutoutAvoidDp)
        val leftTextVisible = compactLeftText?.visibility == View.VISIBLE
        if (config.cutoutPreset == 1) {
            val minGap = avoid.coerceAtLeast(dp(24))
            var changed = false
            if (sp.visibility != View.VISIBLE) {
                sp.visibility = View.VISIBLE
                changed = true
            }
            if (sp.minimumWidth != minGap) {
                sp.minimumWidth = minGap
                changed = true
            }
            if (lp != null && (lp.width != 0 || lp.weight != 1f)) {
                lp.width = 0
                lp.weight = 1f
                sp.layoutParams = lp
            } else if (changed) {
                sp.requestLayout()
            }
        } else if (leftTextVisible) {
            var changed = false
            if (sp.visibility != View.GONE) {
                sp.visibility = View.GONE
                changed = true
            }
            if (sp.minimumWidth != 0) {
                sp.minimumWidth = 0
                changed = true
            }
            if (lp != null && (lp.width != 0 || lp.weight != 0f)) {
                lp.width = 0
                lp.weight = 0f
                sp.layoutParams = lp
            } else if (changed) {
                sp.requestLayout()
            }
        } else {
            var changed = false
            if (sp.visibility != View.VISIBLE) {
                sp.visibility = View.VISIBLE
                changed = true
            }
            if (sp.minimumWidth != 0) {
                sp.minimumWidth = 0
                changed = true
            }
            if (lp != null && (lp.width != 0 || lp.weight != 1f)) {
                lp.width = 0
                lp.weight = 1f
                sp.layoutParams = lp
            } else if (changed) {
                sp.requestLayout()
            }
        }
    }

    private fun expandedTopPaddingPx(): Int {
        return if (config.cutoutAvoidDp > 0 && config.expandedOffsetYdp < 36) dp(24) else dp(14)
    }

    private fun buildExpandedLayout(parent: FrameLayout) {
        val container = FrameLayout(context).apply {
            visibility = View.GONE
            alpha = 0f
        }

        val expTop = expandedTopPaddingPx()

        // 1. Standard / System / Live expanded card
        val stdCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), expTop, dp(16), dp(14))
            visibility = View.GONE
        }
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val stdIconSlot = View(context).apply {
            visibility = View.INVISIBLE
        }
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
        headerRow.addView(stdIconSlot, stdIconLp)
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

        // 2. Media expanded card
        val mediaCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), expTop, dp(16), dp(14))
            visibility = View.GONE
        }
        val mediaTop = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val mediaIconSlot = View(context).apply {
            visibility = View.INVISIBLE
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
        mediaTop.addView(mediaIconSlot, mediaIconLp)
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
        seekBar.seekable = true
        seekBar.barHeightPx = dpF(4f)
        seekBar.onSeekChanged = { prog, fromUser ->
            if (fromUser) {
                val dur = currentMediaDurationMs()
                if (dur > 0L) {
                    val targetMs = ((dur * prog.toLong()) / 1000L).coerceIn(0L, dur)
                    val rem = (dur - targetMs).coerceAtLeast(0L)
                    expandedMediaTimeElapsed?.text = formatDurationMs(targetMs)
                    expandedMediaTimeLeft?.text = "-" + formatDurationMs(rem)
                }
            }
        }
        seekBar.onSeekCommitted = { prog ->
            val item = currentPrimary
            val dur = currentMediaDurationMs()
            if (item?.mediaController != null && dur > 0L) {
                val targetMs = ((dur * prog.toLong()) / 1000L).coerceIn(0L, dur)
                try {
                    item.mediaController.transportControls.seekTo(targetMs)
                    triggerHaptic(seekBar)
                } catch (_: Throwable) {
                }
            }
        }
        seekRow.addView(timeElapsed, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        seekRow.addView(
            seekBar,
            LinearLayout.LayoutParams(0, dp(24), 1f).apply {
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

        // 3. Call expanded card
        val callRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), expTop, dp(14), dp(14))
            visibility = View.GONE
        }
        val callIconSlot = View(context).apply {
            visibility = View.INVISIBLE
        }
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
        callRow.addView(callIconSlot, callIconLp)
        callRow.addView(callInfoCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        callRow.addView(callActionsRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        container.addView(stdCol, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        container.addView(mediaCol, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        container.addView(callRow, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))

        parent.addView(container, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        expandedCol = container
        expandedStdGroup = stdCol
        expandedStdIconSlot = stdIconSlot
        expandedAppHeader = appHeader
        expandedTitle = stdTitle
        expandedSubtitle = stdSub
        expandedMetaBadge = metaBadge
        expandedStdProgress = stdProg
        expandedStdActions = stdActions

        expandedMediaGroup = mediaCol
        expandedMediaIconSlot = mediaIconSlot
        expandedMediaTitle = mediaTitle
        expandedMediaArtist = mediaArtist
        expandedMediaWave = mediaWave
        expandedMediaSeekRow = seekRow
        expandedMediaTimeElapsed = timeElapsed
        expandedMediaSeekBar = seekBar
        expandedMediaTimeLeft = timeLeft
        expandedMediaControls = controlsRow

        expandedCallGroup = callRow
        expandedCallIconSlot = callIconSlot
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
            val secType = if (sec.iconType != IslandIconType.NONE) sec.iconType else sec.expandedIconType
            secondaryIcon?.setIcon(sec.icon, secType, sec.accentColor, circle = sec.moduleType != ModuleType.MEDIA, progress = sec.progress)
        }

        // 2. Single Shared Main Icon (identical icon in compact & expanded states)
        val unifiedType = when {
            item.iconType != IslandIconType.NONE -> item.iconType
            item.expandedIconType != IslandIconType.NONE -> item.expandedIconType
            else -> IslandIconType.NOTIFICATION_DEFAULT
        }
        sharedIconIsWideBadge = item.icon == null && unifiedType.isWideBadge()
        sharedIconIsMedia = item.moduleType == ModuleType.MEDIA
        sharedMainIcon?.let { iconView ->
            if (trackChanged) {
                playIconFlipAnimation(iconView) {
                    iconView.setIcon(item.icon, unifiedType, item.accentColor, circle = !sharedIconIsMedia || !expanded, progress = item.progress)
                }
            } else {
                iconView.setIcon(item.icon, unifiedType, item.accentColor, circle = !sharedIconIsMedia || !expanded, progress = item.progress)
            }
        }

        // 3. Compact Row
        bindCompactRow(item, dispTitle)

        // 4. Expanded Card (Standard / Media / Call)
        when {
            item.moduleType == ModuleType.MEDIA -> {
                expandedStdGroup?.visibility = View.GONE
                expandedCallGroup?.visibility = View.GONE
                expandedMediaGroup?.visibility = View.VISIBLE
                bindMediaExpanded(item, dispTitle, dispSub)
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

        lastMediaTrackTitle = if (item.moduleType == ModuleType.MEDIA) dispTitle else null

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
            alignHighlight = alignPreviewMode,
            cutoutPreset = config.cutoutPreset,
            cutoutAvoidPx = dpF(config.cutoutAvoidDp.toFloat()),
        )
    }

    private fun bindCompactRow(item: IslandItem, dispTitle: String) {
        val iconSlot = compactIconSlot ?: return
        val leftText = compactLeftText ?: return
        val rightText = compactRightText ?: return
        val rightIcon = compactRightIcon ?: return
        val wave = compactWave ?: return

        val pillH = (dp(config.pillHeightDp) + dp(config.sizeAddYdp)).coerceAtLeast(dp(28))
        val iconCircleSize = (pillH - dp(12)).coerceIn(dp(20), dp(30))
        val badgeH = (pillH - dp(12)).coerceIn(dp(16), dp(24))
        val badgeW = (badgeH * 1.42f).roundToInt()

        val slotW = if (sharedIconIsWideBadge) badgeW else iconCircleSize
        val slotH = if (sharedIconIsWideBadge) badgeH else iconCircleSize
        val slotLp = iconSlot.layoutParams as LinearLayout.LayoutParams
        if (slotLp.width != slotW || slotLp.height != slotH) {
            slotLp.width = slotW
            slotLp.height = slotH
            iconSlot.layoutParams = slotLp
        }

        fun sizeRightIconView(v: IslandIconView, type: IslandIconType) {
            val lp = v.layoutParams as LinearLayout.LayoutParams
            val targetW = if (type.isWideBadge()) badgeW else iconCircleSize
            val targetH = if (type.isWideBadge()) badgeH else iconCircleSize
            if (lp.width != targetW || lp.height != targetH) {
                lp.width = targetW
                lp.height = targetH
                v.layoutParams = lp
            }
        }

        val allowLeftText = config.cutoutPreset != 1

        when (item.compactLayoutStyle) {
            CompactStyle.SYSTEM_TEXT_LEFT -> {
                if (allowLeftText) {
                    leftText.visibility = View.VISIBLE
                    leftText.text = dispTitle
                    leftText.setTextColor(Color.WHITE)
                } else {
                    leftText.visibility = View.GONE
                }
                wave.setState(item.accentColor, isPlaying = false, isScreenOn = false)
                wave.visibility = View.GONE

                if (item.rightIconType != IslandIconType.NONE) {
                    rightIcon.visibility = View.VISIBLE
                    sizeRightIconView(rightIcon, item.rightIconType)
                    rightIcon.setIcon(null, item.rightIconType, item.accentColor, circle = true, progress = item.progress)
                } else {
                    rightIcon.visibility = View.GONE
                }
            }
            CompactStyle.RINGER -> {
                leftText.visibility = View.GONE
                wave.setState(item.accentColor, isPlaying = false, isScreenOn = false)
                wave.visibility = View.GONE
                rightIcon.visibility = View.GONE
            }
            CompactStyle.MEDIA -> {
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
                    sizeRightIconView(rightIcon, IslandIconType.WAVEFORM_STATIC)
                    rightIcon.setIcon(null, IslandIconType.WAVEFORM_STATIC, item.accentColor, circle = false)
                }
            }
            CompactStyle.TIMER, CompactStyle.RECORDING, CompactStyle.DOWNLOAD -> {
                leftText.visibility = View.GONE
                wave.setState(item.accentColor, isPlaying = false, isScreenOn = false)
                wave.visibility = View.GONE
                rightIcon.visibility = View.GONE
            }
            CompactStyle.CALL -> {
                leftText.visibility = View.GONE
                wave.setState(item.accentColor, isPlaying = false, isScreenOn = false)
                wave.visibility = View.GONE
                if (item.chronometerBaseElapsedMs <= 0L && item.rightIconType != IslandIconType.NONE) {
                    rightIcon.visibility = View.VISIBLE
                    sizeRightIconView(rightIcon, item.rightIconType)
                    rightIcon.setIcon(null, item.rightIconType, item.accentColor, circle = true)
                } else {
                    rightIcon.visibility = View.GONE
                }
            }
            CompactStyle.STANDARD -> {
                // Notifications in compact mode show ONLY the app icon + right message/reply icon (no title text)
                if (item.moduleType == ModuleType.NOTIFICATION || !allowLeftText) {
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
                    sizeRightIconView(rightIcon, item.rightIconType)
                    rightIcon.setIcon(null, item.rightIconType, item.accentColor, circle = true)
                } else {
                    rightIcon.visibility = View.GONE
                }
            }
        }
        updateCompactSpacerLayout()
    }

    private fun bindStandardExpanded(item: IslandItem, dispTitle: String, dispSub: String, maskSensitive: Boolean) {
        expandedStdIconSlot?.let { slot ->
            val lp = slot.layoutParams as LinearLayout.LayoutParams
            val targetW = if (sharedIconIsWideBadge) dp(54) else dp(50)
            val targetH = if (sharedIconIsWideBadge) dp(38) else dp(50)
            if (lp.width != targetW || lp.height != targetH) {
                lp.width = targetW
                lp.height = targetH
                slot.layoutParams = lp
            }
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

    private fun bindMediaExpanded(item: IslandItem, dispTitle: String, dispSub: String) {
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
                rightText?.visibility = View.GONE
                if (item.badgeText.isNotBlank() && item.moduleType != ModuleType.MEDIA && item.moduleType != ModuleType.NOTIFICATION) {
                    metaBadge?.visibility = View.VISIBLE
                    metaBadge?.text = item.badgeText
                } else {
                    metaBadge?.visibility = View.GONE
                }
            }
        }

        if (item.liveChargingPower && expanded) {
            val info = ChargingPowerReader.read(context)
            if (info != null) {
                if (info.watts > 0.1f) {
                    metaBadge?.visibility = View.VISIBLE
                    metaBadge?.text = String.format("%.1fW", info.watts)
                    metaBadge?.setTextColor(item.accentColor)
                    val pctPrefix = if (info.batteryPct >= 0) "电量 ${info.batteryPct}% · " else ""
                    expandedSubtitle?.visibility = View.VISIBLE
                    expandedSubtitle?.text = String.format("%s%.2fV · %.2fA 实时功率", pctPrefix, info.volts, info.amps)
                } else if (info.batteryPct >= 0) {
                    metaBadge?.visibility = View.VISIBLE
                    metaBadge?.text = "${info.batteryPct}%"
                    expandedSubtitle?.visibility = View.VISIBLE
                    expandedSubtitle?.text = String.format("当前电量 %d%% · %.2fV", info.batteryPct, info.volts)
                }
                if (info.batteryPct in 0..100) {
                    expandedStdProgress?.visibility = View.VISIBLE
                    expandedStdProgress?.setProgressState(info.batteryPct, 100, item.accentColor)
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
                        if (expandedMediaSeekBar?.isScrubbing != true) {
                            expandedMediaSeekBar?.setProgressState(((curPos * 1000L) / dur).toInt(), 1000, Color.WHITE)
                            expandedMediaTimeElapsed?.text = formatDurationMs(curPos)
                            expandedMediaTimeLeft?.text = "-" + formatDurationMs(rem)
                        }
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

    private fun currentMediaDurationMs(): Long {
        val mc = currentPrimary?.mediaController ?: return 0L
        return try {
            mc.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        } catch (_: Throwable) {
            0L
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
        // Close/dismiss button intentionally removed: expanded cards support right-swipe to close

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
            sendPendingIntentSafely(act.pendingIntent)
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
        val item = currentPrimary ?: return
        if (alignPreviewMode || item.moduleType == ModuleType.PREVIEW) return

        var launched = false
        val pi = item.contentIntent
        if (pi != null) {
            // Send the notification/session PendingIntent directly (deep-links to exact chat/contact in WeChat/QQ, etc.)
            launched = sendPendingIntentSafely(pi)
        }
        if (!launched && !item.packageName.isNullOrBlank()) {
            try {
                val launchIntent = context.packageManager.getLaunchIntentForPackage(item.packageName)
                if (launchIntent != null) {
                    launchIntent.addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED,
                    )
                    val opts = buildBalAllowedOptions()
                    if (opts != null) {
                        context.startActivity(launchIntent, opts)
                    } else {
                        context.startActivity(launchIntent)
                    }
                    launched = true
                }
            } catch (_: Throwable) {
            }
        }

        setExpanded(false)
        if (launched && (item.moduleType == ModuleType.NOTIFICATION || item.expiresAtMs > 0L)) {
            stateManager.remove(item.id)
        }
    }

    private fun sendPendingIntentSafely(pi: PendingIntent): Boolean {
        return try {
            val opts = buildBalAllowedOptions()
            if (opts != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                pi.send(context, 0, null, null, null, null, opts)
            } else {
                pi.send()
            }
            true
        } catch (_: Throwable) {
            try {
                pi.send()
                true
            } catch (_: Throwable) {
                false
            }
        }
    }

    private fun buildBalAllowedOptions(): Bundle? {
        return try {
            val opts = ActivityOptions.makeBasic()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                opts.setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                )
            }
            try {
                val m = ActivityOptions::class.java.getMethod(
                    "setPendingIntentBackgroundActivityLaunchAllowed",
                    Boolean::class.javaPrimitiveType,
                )
                m.invoke(opts, true)
            } catch (_: Throwable) {
            }
            opts.toBundle()
        } catch (_: Throwable) {
            null
        }
    }

    private fun setExpanded(expand: Boolean) {
        val item = currentPrimary
        if (!expand && alignPreviewMode && alignPreviewExpanded) return
        if (expand && item != null && !item.expandable && !alignPreviewMode) return
        if (expanded == expand) return
        mainHandler.removeCallbacks(autoExpandRunnable)
        expanded = expand
        if (item != null) {
            if (expand && item.liveChargingPower) {
                updateDynamicTextAndProgress(item)
            }
            if (item.chronometerBaseElapsedMs > 0L ||
                (expand && item.moduleType == ModuleType.MEDIA && item.isPlaying) ||
                (expand && item.liveChargingPower)
            ) {
                scheduleLiveTickIfNeeded(item)
            }
            if (!expand && item.expiresAtMs > 0L) {
                scheduleNextExpiry(stateManager.earliestExpiry())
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
        val pillW = (dp(config.pillWidthDp) + dp(config.sizeAddXdp)).coerceIn(dp(100), screenW - dp(8))
        val pillH = (dp(config.pillHeightDp) + dp(config.sizeAddYdp)).coerceAtLeast(dp(28))

        val baseX = when (config.cutoutPreset) {
            0 -> dp(12)
            2 -> screenW - pillW - dp(12)
            else -> (screenW - pillW) / 2
        }
        val pillX = (baseX + dp(config.offsetXdp)).coerceIn(0, (screenW - pillW).coerceAtLeast(0))
        val pillY = dp(config.offsetYdp).coerceAtLeast(0)

        val dotW = (pillH * 0.65f).coerceAtLeast(dpF(18f))
        val dotH = (pillH * 0.72f).coerceAtLeast(dpF(18f))
        val dotX = when (config.cutoutPreset) {
            0 -> pillX.toFloat()
            2 -> (pillX + pillW - dotW)
            else -> pillX + (pillW - dotW) * 0.5f
        }
        val dotY = pillY + (pillH - dotH) * 0.5f

        val secSize = pillH
        val secGap = dp(8)
        val secX = run {
            val rightCandidate = pillX + pillW + secGap
            if (rightCandidate + secSize <= screenW - dp(4)) {
                rightCandidate
            } else {
                (pillX - secGap - secSize).coerceAtLeast(dp(4))
            }
        }
        val secTuckedX = if (secX < pillX) pillX.toFloat() else (pillX + pillW - secSize).toFloat()

        val baseExpW = (screenW - dp(24)).coerceIn(pillW, dp(360))
        val expW = (baseExpW + dp(config.expandedWidthAddDp))
            .coerceIn(maxOf(pillW, dp(220)), (screenW - dp(8)).coerceAtLeast(pillW))
        val expTopExtra = if (config.cutoutAvoidDp > 0 && config.expandedOffsetYdp < 36) dp(10) else 0
        val baseExpH = when {
            item == null -> dp(96) + expTopExtra
            item.moduleType == ModuleType.MEDIA -> dp(if (config.mediaShowProgress) 156 else 132) + expTopExtra
            item.compactLayoutStyle == CompactStyle.CALL -> dp(82) + expTopExtra
            else -> {
                val hasProgress = item.progress in 0..item.progressMax
                val hasActions = item.actions.isNotEmpty() || item.contentIntent != null
                dp(
                    96 +
                        (if (hasProgress) 18 else 0) +
                        (if (hasActions) 50 else 0),
                ) + expTopExtra
            }
        }
        val expH = (baseExpH + dp(config.expandedHeightAddDp)).coerceAtLeast(maxOf(pillH, dp(72)))
        val expR = if (item?.compactLayoutStyle == CompactStyle.CALL) {
            dpF(41f)
        } else {
            dpF(config.expandedRadiusDp.toFloat())
        }
        val baseExpCenterX = (screenW / 2) +
            (if (config.cutoutPreset == 1) dp(config.offsetXdp) else 0) +
            dp(config.expandedOffsetXdp)
        val baseExpCenterY = dp(config.expandedOffsetYdp) + baseExpH / 2
        val expX = (baseExpCenterX - expW / 2).coerceIn(dp(4), (screenW - expW - dp(4)).coerceAtLeast(dp(4)))
        val expY = (baseExpCenterY - expH / 2).coerceAtLeast(0)

        val minContentY = minOf(pillY, expY)
        val maxContentB = maxOf(pillY + pillH, expY + expH)
        val envX: Int
        val envW: Int
        val envY: Int
        val envH: Int
        if (alignPreviewMode) {
            envX = 0
            envW = screenW
            envY = 0
            envH = maxContentB + dp(64)
        } else {
            val overshootPad = dp(28)
            val includeSecInEnvelope = showSecondary || trackSecondaryAlpha.value > 0.01f
            val minContentX = if (includeSecInEnvelope) minOf(pillX, expX, secX) else minOf(pillX, expX)
            val maxContentR = if (includeSecInEnvelope) maxOf(pillX + pillW, expX + expW, secX + secSize) else maxOf(pillX + pillW, expX + expW)

            envX = (minContentX - overshootPad).coerceAtLeast(0)
            val envR = (maxContentR + overshootPad).coerceAtMost(screenW)
            envY = minContentY.coerceAtLeast(0)
            envW = (envR - envX).coerceAtLeast(pillW)
            envH = (maxContentB - envY) + dp(28)
        }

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
        val targetMorph = if (expanded) 1f else 0f

        val snap = immediate || isReducedMotion()
        val wasAttached = windowAttached
        val expandedChanged = lastExpanded != expanded
        lastExpanded = expanded

        val preset = config.springPreset

        if (!wasAttached) {
            trackX.snapTo(g.dotX)
            trackY.snapTo(g.dotY)
            trackW.snapTo(g.dotW)
            trackH.snapTo(g.dotH)
            trackR.snapTo(g.dotH * 0.5f)
            trackMorphProgress.snapTo(targetMorph)
            trackCapsuleAlpha.snapTo(if (snap) 1f else 0f)
            trackCompactAlpha.snapTo(if (snap && !expanded) 1f else 0f)
            trackExpandedAlpha.snapTo(if (snap && expanded) 1f else 0f)
            trackSecondarySlide.snapTo(0f)
            trackSecondaryAlpha.snapTo(0f)
            springPress.snapTo(1f)
            springDragX.snapTo(0f)
            springDragY.snapTo(0f)

            // Attach compact entrance directly at settledCompact bounds so WindowManager.updateViewLayout()
            // is NEVER called when the entrance settles — completely eliminating the 1-frame appear jump.
            val useAnimEnvelope = expanded || alignPreviewMode
            attachWindow(
                x = if (useAnimEnvelope) g.animEnvX else g.settledCompactX,
                y = if (useAnimEnvelope) g.animEnvY else g.settledCompactY,
                w = if (useAnimEnvelope) g.animEnvW else g.settledCompactW,
                h = if (useAnimEnvelope) g.animEnvH else g.settledCompactH,
                animMode = useAnimEnvelope,
            )
        } else if (expanded || expandedChanged || alignPreviewMode || animatingOrExpandedMode) {
            ensureAnimationWindowEnvelope()
        }

        if (snap) {
            trackX.snapTo(targetX)
            trackY.snapTo(targetY)
            trackW.snapTo(targetW)
            trackH.snapTo(targetH)
            trackR.snapTo(targetR)
            trackMorphProgress.snapTo(targetMorph)
            trackCapsuleAlpha.snapTo(1f)
            trackCompactAlpha.snapTo(if (expanded) 0f else 1f)
            trackExpandedAlpha.snapTo(if (expanded) 1f else 0f)
            trackSecondarySlide.snapTo(if (showSecondary) 1f else 0f)
            trackSecondaryAlpha.snapTo(if (showSecondary) 1f else 0f)
            applyCurrentGeometryToViews()
            if (!alignPreviewMode) {
                onAnimationsSettled()
            }
            return
        }

        if (!wasAttached || forceEntranceTransition) {
            val enterSec = when (preset) {
                0 -> 0.30f
                2 -> 0.44f
                else -> 0.38f
            }
            // Use smooth non-overshooting FAST_OUT_SLOW_IN inside settledCompact bounds so
            // the capsule never clips or triggers a post-animation WindowManager jump.
            trackX.animateTo(targetX, enterSec, CurveType.FAST_OUT_SLOW_IN)
            trackY.animateTo(targetY, enterSec, CurveType.FAST_OUT_SLOW_IN)
            trackW.animateTo(targetW, enterSec, CurveType.FAST_OUT_SLOW_IN)
            trackH.animateTo(targetH, enterSec, CurveType.FAST_OUT_SLOW_IN)
            trackR.animateTo(targetR, enterSec, CurveType.FAST_OUT_SLOW_IN)
            trackMorphProgress.snapTo(targetMorph)
            trackCapsuleAlpha.animateTo(1f, 0.12f, CurveType.FAST_OUT_SLOW_IN)
            if (expanded) {
                trackCompactAlpha.animateTo(0f, 0.12f, CurveType.FAST_OUT_SLOW_IN)
                trackExpandedAlpha.animateTo(1f, 0.28f, CurveType.FAST_OUT_SLOW_IN, delaySec = 0.08f)
            } else {
                trackCompactAlpha.animateTo(1f, 0.22f, CurveType.FAST_OUT_SLOW_IN)
                trackExpandedAlpha.animateTo(0f, 0.12f, CurveType.FAST_OUT_SLOW_IN)
            }
        } else if (expandedChanged && expanded) {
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
            trackMorphProgress.animateTo(1f, expandSec, CurveType.DAMPED_EXPAND, param1 = amp, param2 = freq)
            trackCapsuleAlpha.animateTo(1f, 0.12f, CurveType.FAST_OUT_SLOW_IN)
            trackCompactAlpha.animateTo(0f, 0.15f, CurveType.FAST_OUT_SLOW_IN)
            trackExpandedAlpha.animateTo(1f, expandSec * 0.5f, CurveType.FAST_OUT_SLOW_IN, delaySec = 0.06f)
        } else if (expandedChanged && !expanded) {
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
            trackMorphProgress.animateTo(0f, collapseSec, collapseCurve)
            trackCapsuleAlpha.animateTo(1f, 0.12f, CurveType.FAST_OUT_SLOW_IN)
            trackExpandedAlpha.animateTo(0f, 0.18f, CurveType.FAST_OUT_SLOW_IN)
            trackCompactAlpha.animateTo(1f, 0.24f, CurveType.FAST_OUT_SLOW_IN, delaySec = 0.10f)
        } else {
            val morphSec = if (isConfigRefresh) 0.18f else 0.34f
            trackX.animateTo(targetX, morphSec, CurveType.FAST_OUT_SLOW_IN)
            trackY.animateTo(targetY, morphSec, CurveType.FAST_OUT_SLOW_IN)
            trackW.animateTo(targetW, morphSec, CurveType.FAST_OUT_SLOW_IN)
            trackH.animateTo(targetH, morphSec, CurveType.FAST_OUT_SLOW_IN)
            trackR.animateTo(targetR, morphSec, CurveType.FAST_OUT_SLOW_IN)
            trackMorphProgress.animateTo(targetMorph, morphSec, CurveType.FAST_OUT_SLOW_IN)
            trackCapsuleAlpha.animateTo(1f, 0.15f, CurveType.FAST_OUT_SLOW_IN)
            trackCompactAlpha.animateTo(if (expanded) 0f else 1f, 0.18f, CurveType.FAST_OUT_SLOW_IN)
            trackExpandedAlpha.animateTo(if (expanded) 1f else 0f, 0.18f, CurveType.FAST_OUT_SLOW_IN)
        }

        if (showSecondary) {
            val secDelay = if (!wasAttached) 0.18f else 0f
            trackSecondarySlide.animateTo(1f, 0.30f, CurveType.FAST_OUT_SLOW_IN, delaySec = secDelay)
            trackSecondaryAlpha.animateTo(1f, 0.175f, CurveType.FAST_OUT_SLOW_IN, delaySec = secDelay + 0.05f)
        } else {
            trackSecondarySlide.animateTo(0f, 0.28f, CurveType.FAST_OUT_SLOW_IN)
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

        val hideSec = if (config.springPreset == 0) 0.24f else 0.32f
        trackCompactAlpha.animateTo(0f, 0.16f, CurveType.FAST_OUT_SLOW_IN)
        trackExpandedAlpha.animateTo(0f, 0.16f, CurveType.FAST_OUT_SLOW_IN)
        trackSecondarySlide.animateTo(0f, 0.22f, CurveType.FAST_OUT_SLOW_IN)
        trackSecondaryAlpha.animateTo(0f, 0.14f, CurveType.FAST_OUT_SLOW_IN)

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
        if (internalInsetsHooked) {
            val neededH = maxOf(g.animEnvY + g.animEnvH + dp(24), dp(360))
            if (lp.width != g.screenW || lp.height < neededH) {
                lp.x = 0
                lp.y = 0
                lp.width = g.screenW
                lp.height = maxOf(lp.height, neededH)
                try {
                    windowManager.updateViewLayout(rf, lp)
                } catch (_: Throwable) {
                }
            }
            rf.requestLayout()
            return
        }
        if (!animatingOrExpandedMode ||
            lp.x != g.animEnvX || lp.y != g.animEnvY ||
            lp.width != g.animEnvW || lp.height != g.animEnvH
        ) {
            val sizeChanged = lp.width != g.animEnvW || lp.height != g.animEnvH
            animatingOrExpandedMode = true
            lp.x = g.animEnvX
            lp.y = g.animEnvY
            lp.width = g.animEnvW
            lp.height = g.animEnvH
            try {
                windowManager.updateViewLayout(rf, lp)
            } catch (_: Throwable) {
            }
            if (!sizeChanged) {
                committedWinX = lp.x
                committedWinY = lp.y
                applyCurrentGeometryToViews()
            }
        }
    }

    private fun shrinkWindowToCompactIfSettled() {
        val rf = rootFrame ?: return
        if (internalInsetsHooked) {
            if (windowAttached) {
                rf.requestLayout()
            }
            return
        }
        if (alignPreviewMode) return
        val lp = winParams ?: return
        if (!windowAttached || expanded || hiding || currentPrimary == null) return
        val g = computeGeometry(currentPrimary, showSecondary = currentSecondary != null)
        latestGeom = g
        if (!animatingOrExpandedMode &&
            lp.x == g.settledCompactX && lp.y == g.settledCompactY &&
            lp.width == g.settledCompactW && lp.height == g.settledCompactH
        ) {
            return
        }
        val sizeChanged = lp.width != g.settledCompactW || lp.height != g.settledCompactH
        animatingOrExpandedMode = false
        lp.x = g.settledCompactX
        lp.y = g.settledCompactY
        lp.width = g.settledCompactW
        lp.height = g.settledCompactH
        try {
            windowManager.updateViewLayout(rf, lp)
        } catch (_: Throwable) {
        }
        if (!sizeChanged) {
            committedWinX = lp.x
            committedWinY = lp.y
            applyCurrentGeometryToViews()
        }
    }

    private fun onAnimationsSettled() {
        val pendingDismiss = swipeDismissPendingId
        if (pendingDismiss != null) {
            swipeDismissPendingId = null
            expanded = false
            lastExpanded = false
            trackSwipeX.snapTo(0f)
            trackSwipeAlpha.snapTo(1f)
            stateManager.remove(pendingDismiss)
            return
        }
        if (hiding || currentPrimary == null || !config.enabled || isSuppressed(currentPrimary) || trackCapsuleAlpha.value <= 0.02f) {
            hiding = false
            removeWindowImmediate()
            return
        }
        if (internalInsetsHooked) {
            rootFrame?.requestLayout()
        } else if (!expanded && !alignPreviewMode) {
            shrinkWindowToCompactIfSettled()
        }
    }

    private fun applyCurrentGeometryToViews() {
        val cap = capsuleFrame ?: return
        val lp = winParams ?: return
        val rf = rootFrame ?: return
        if (rf.visibility != View.VISIBLE) rf.visibility = View.VISIBLE

        val g = latestGeom
        val originX = committedWinX.toFloat()
        val originY = committedWinY.toFloat()

        // 1. Secondary Bubble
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
                    alignHighlight = alignPreviewMode,
                )
            } else if (secFrame.visibility != View.GONE) {
                secFrame.visibility = View.GONE
            }
        }

        // 2. Primary Capsule (ultra-subtle directional edge-stretch: only the dragged edge extends)
        val stretchX = springDragX.value
        val stretchY = springDragY.value
        val edgeDeltaW = abs(stretchX)
        val edgeDeltaH = abs(stretchY)
        val edgeShiftX = if (stretchX < 0f) stretchX else 0f
        val edgeShiftY = if (stretchY < 0f) stretchY else 0f

        val cw = (trackW.value + edgeDeltaW).roundToInt().coerceAtLeast(dp(16))
        val ch = (trackH.value + edgeDeltaH).roundToInt().coerceAtLeast(dp(16))
        val capLp = cap.layoutParams as FrameLayout.LayoutParams
        if (capLp.width != cw || capLp.height != ch) {
            capLp.width = cw
            capLp.height = ch
            cap.layoutParams = capLp
        }

        cap.translationX = (trackX.value - originX) + edgeShiftX + trackSwipeX.value
        cap.translationY = (trackY.value - originY) + edgeShiftY
        cap.scaleX = springPress.value
        cap.scaleY = springPress.value
        cap.alpha = (trackCapsuleAlpha.value * trackSwipeAlpha.value).coerceIn(0f, 1f)

        val itemAccent = currentPrimary?.accentColor ?: 0xFF60A5FA.toInt()
        capsuleBg?.update(
            cornerRadiusPx = trackR.value,
            glassyStyle = config.capsuleStyle == 1,
            accentColor = itemAccent,
            density = density,
            alignHighlight = alignPreviewMode,
            cutoutPreset = config.cutoutPreset,
            cutoutAvoidPx = dpF(config.cutoutAvoidDp.toFloat()),
        )

        // 3. Compact vs Expanded internal cross-fade (text & controls only; main icon is shared!)
        val cAlpha = trackCompactAlpha.value.coerceIn(0f, 1f)
        val eAlpha = trackExpandedAlpha.value.coerceIn(0f, 1f)
        compactRow?.alpha = cAlpha
        compactRow?.visibility = if (cAlpha > 0.01f) View.VISIBLE else View.GONE
        expandedCol?.alpha = eAlpha
        expandedCol?.visibility = if (eAlpha > 0.01f) View.VISIBLE else View.GONE

        // 4. Single Shared Main Icon: pure smooth translation & scaling between compact and expanded
        updateSharedIconTransform(g, ch.toFloat())
    }

    private fun updateSharedIconTransform(g: GeometrySnapshot, currentCapH: Float) {
        val icon = sharedMainIcon ?: return
        val item = currentPrimary
        if (item == null) {
            icon.visibility = View.GONE
            return
        }
        if (icon.visibility != View.VISIBLE) icon.visibility = View.VISIBLE

        val baseSize = dpF(SHARED_ICON_BASE_DP.toFloat()).coerceAtLeast(1f)
        val t = trackMorphProgress.value.coerceIn(0f, 1f)

        val iconCircleSize = (g.pillH - dp(12)).coerceIn(dp(20), dp(30)).toFloat()
        val badgeH = (g.pillH - dp(12)).coerceIn(dp(16), dp(24)).toFloat()
        val badgeW = badgeH * 1.42f
        val cW = if (sharedIconIsWideBadge) badgeW else iconCircleSize
        val cH = if (sharedIconIsWideBadge) badgeH else iconCircleSize
        val cX = (dp(8) + if (config.cutoutPreset == 0) dp(config.cutoutAvoidDp) else 0).toFloat()
        val cY = (currentCapH - cH) * 0.5f

        val expTop = expandedTopPaddingPx().toFloat()
        val eW: Float
        val eH: Float
        val eX: Float
        val eY: Float
        when {
            item.moduleType == ModuleType.MEDIA -> {
                eW = dpF(56f)
                eH = dpF(56f)
                eX = dpF(16f)
                eY = expTop
            }
            item.compactLayoutStyle == CompactStyle.CALL -> {
                eW = dpF(50f)
                eH = dpF(50f)
                eX = dpF(14f)
                val availH = (g.expH - expTop - dpF(14f)).coerceAtLeast(eH)
                eY = expTop + (availH - eH) * 0.5f
            }
            else -> {
                eW = if (sharedIconIsWideBadge) dpF(54f) else dpF(50f)
                eH = if (sharedIconIsWideBadge) dpF(38f) else dpF(50f)
                eX = dpF(16f)
                eY = expTop
            }
        }

        val curW = cW + (eW - cW) * t
        val curH = cH + (eH - cH) * t
        val curX = cX + (eX - cX) * t
        val curY = cY + (eY - cY) * t

        icon.translationX = curX
        icon.translationY = curY
        icon.scaleX = (curW / baseSize).coerceAtLeast(0.1f)
        icon.scaleY = (curH / baseSize).coerceAtLeast(0.1f)
        icon.alpha = 1f

        if (sharedIconIsMedia) {
            icon.setCornerFraction(0.5f + (0.24f - 0.5f) * t)
        } else {
            icon.setCornerFraction(0.5f)
        }
    }

    private fun playIconFlipAnimation(view: IslandIconView, swapAtHalfway: () -> Unit) {
        iconFlipAnimator?.cancel()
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
        iconFlipAnimator = anim
        anim.start()
    }

    private fun playRingerShakeAnimation() {
        val icon = sharedMainIcon ?: return
        ringerShakeAnimator?.cancel()
        val baseX = icon.translationX
        val anim = ObjectAnimator.ofFloat(icon, View.TRANSLATION_X, baseX, baseX + dpF(2.5f)).apply {
            startDelay = 240L
            duration = 250L
            interpolator = CycleInterpolator(1f)
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    applyCurrentGeometryToViews()
                }

                override fun onAnimationCancel(animation: Animator) {
                    applyCurrentGeometryToViews()
                }
            })
        }
        ringerShakeAnimator = anim
        anim.start()
    }

    private fun cancelMicroAnimators() {
        iconFlipAnimator?.cancel()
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

        val hooked = installInternalInsetsListener(rf)
        val g = latestGeom
        val attachX = if (hooked) 0 else x
        val attachY = if (hooked) 0 else y
        val attachW = if (hooked) g.screenW.coerceAtLeast(w) else w
        val attachH = if (hooked) maxOf(g.animEnvY + g.animEnvH + dp(24), dp(360), h) else h
        animatingOrExpandedMode = if (hooked) true else animMode

        for (winType in candidateTypes) {
            val lp = WindowManager.LayoutParams(attachW, attachH, winType, flags, PixelFormat.TRANSLUCENT).apply {
                gravity = Gravity.TOP or Gravity.START
                this.x = attachX
                this.y = attachY
                title = "AtollUI"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            try {
                windowManager.addView(rf, lp)
                winParams = lp
                committedWinX = attachX
                committedWinY = attachY
                windowAttached = true
                applyCurrentGeometryToViews()
                if (hooked) {
                    rf.requestLayout()
                }
                return
            } catch (_: Throwable) {
            }
        }
        if (hooked) {
            uninstallInternalInsetsListener(rf)
        }
    }

    private fun installInternalInsetsListener(rf: FrameLayout): Boolean {
        uninstallInternalInsetsListener(rf)
        return try {
            val listenerClass = Class.forName("android.view.ViewTreeObserver\$OnComputeInternalInsetsListener")
            val infoClass = Class.forName("android.view.ViewTreeObserver\$InternalInsetsInfo")
            val setTouchableMethod = infoClass.getMethod("setTouchableInsets", Int::class.javaPrimitiveType)
            val regionField = infoClass.getField("touchableRegion")
            internalInsetsSetTouchableMethod = setTouchableMethod
            internalInsetsTouchableRegionField = regionField

            val proxy = Proxy.newProxyInstance(
                listenerClass.classLoader,
                arrayOf(listenerClass),
            ) { _, method, args ->
                if (method.name == "onComputeInternalInsets" && args != null && args.isNotEmpty()) {
                    applyTouchableRegionInsets(args[0])
                }
                null
            }
            val addMethod = ViewTreeObserver::class.java.getMethod(
                "addOnComputeInternalInsetsListener",
                listenerClass,
            )
            addMethod.invoke(rf.viewTreeObserver, proxy)
            internalInsetsListenerObj = proxy
            internalInsetsHooked = true
            true
        } catch (_: Throwable) {
            internalInsetsHooked = false
            internalInsetsListenerObj = null
            false
        }
    }

    private fun uninstallInternalInsetsListener(rf: FrameLayout?) {
        val listener = internalInsetsListenerObj
        internalInsetsListenerObj = null
        internalInsetsHooked = false
        if (rf == null || listener == null) return
        try {
            val listenerClass = Class.forName("android.view.ViewTreeObserver\$OnComputeInternalInsetsListener")
            val removeMethod = ViewTreeObserver::class.java.getMethod(
                "removeOnComputeInternalInsetsListener",
                listenerClass,
            )
            removeMethod.invoke(rf.viewTreeObserver, listener)
        } catch (_: Throwable) {
        }
    }

    private fun applyTouchableRegionInsets(inoutInfo: Any) {
        try {
            internalInsetsSetTouchableMethod?.invoke(inoutInfo, 3)
            val region = internalInsetsTouchableRegionField?.get(inoutInfo) as? Region ?: return
            if (!windowAttached || hiding || currentPrimary == null) {
                region.setEmpty()
                return
            }
            val pad = dp(4)
            val stretchX = springDragX.value
            val stretchY = springDragY.value
            val shiftX = if (stretchX < 0f) stretchX else 0f
            val shiftY = if (stretchY < 0f) stretchY else 0f
            val left = (trackX.value + shiftX + trackSwipeX.value - pad).roundToInt().coerceAtLeast(0)
            val top = (trackY.value + shiftY - pad).roundToInt().coerceAtLeast(0)
            val right = (trackX.value + shiftX + trackSwipeX.value + trackW.value + abs(stretchX) + pad).roundToInt()
            val bottom = (trackY.value + shiftY + trackH.value + abs(stretchY) + pad).roundToInt()
            region.set(left, top, right.coerceAtLeast(left + 1), bottom.coerceAtLeast(top + 1))

            if (!expanded && trackSecondaryAlpha.value > 0.05f) {
                val g = latestGeom
                val secCurX = g.secTuckedX + (g.secX - g.secTuckedX) * trackSecondarySlide.value
                val sL = (secCurX - pad).roundToInt().coerceAtLeast(0)
                val sT = (g.pillY + (g.pillH - g.secSize) * 0.5f - pad).roundToInt().coerceAtLeast(0)
                val sR = (secCurX + g.secSize + pad).roundToInt()
                val sB = (g.pillY + (g.pillH + g.secSize) * 0.5f + pad).roundToInt()
                region.op(sL, sT, sR.coerceAtLeast(sL + 1), sB.coerceAtLeast(sT + 1), Region.Op.UNION)
            }
        } catch (_: Throwable) {
        }
    }

    private fun removeWindowImmediate() {
        stopChoreographer()
        cancelMicroAnimators()
        val rf = rootFrame
        uninstallInternalInsetsListener(rf)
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

    companion object {
        private const val SHARED_ICON_BASE_DP = 56
    }
}
