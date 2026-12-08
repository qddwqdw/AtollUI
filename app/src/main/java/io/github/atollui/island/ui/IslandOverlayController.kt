package io.github.atollui.island.ui

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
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
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import io.github.atollui.config.IslandConfig
import io.github.atollui.island.model.IslandAction
import io.github.atollui.island.model.IslandItem
import io.github.atollui.island.model.IslandStateManager
import io.github.atollui.island.model.ModuleType
import io.github.atollui.island.modules.MediaModule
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
    private var currentCount = 0
    private var expanded = false
    private var windowAttached = false

    // Springs for interruptible Apple fluid motion
    private val springX = SpringFloat()
    private val springY = SpringFloat()
    private val springW = SpringFloat()
    private val springH = SpringFloat()
    private val springR = SpringFloat()
    private val springAlpha = SpringFloat(valueThreshold = 0.01f, velocityThreshold = 0.05f)
    private val springPress = SpringFloat(initialValue = 1f, stiffness = 420f, dampingRatio = 0.85f, valueThreshold = 0.002f, velocityThreshold = 0.02f)
    private val springDragX = SpringFloat()
    private val springDragY = SpringFloat()

    private var choreographerRunning = false
    private var lastFrameNs = 0L

    private var compactBoundW = 0
    private var compactBoundH = 0
    private var expandedBoundX = 0
    private var expandedBoundY = 0
    private var expandedBoundW = 0
    private var expandedBoundH = 0
    private var animatingOrExpandedMode = false

    private var rootFrame: FrameLayout? = null
    private var capsuleFrame: FrameLayout? = null
    private var capsuleBg: ObsidianCapsuleDrawable? = null

    // Compact UI elements
    private var compactRow: LinearLayout? = null
    private var compactIcon: RoundedIconView? = null
    private var compactTitle: TextView? = null
    private var compactBadge: TextView? = null
    private var compactWave: WaveformView? = null

    // Expanded UI elements
    private var expandedCol: LinearLayout? = null
    private var expandedIcon: RoundedIconView? = null
    private var expandedTitle: TextView? = null
    private var expandedSubtitle: TextView? = null
    private var expandedMetaBadge: TextView? = null
    private var expandedProgress: ProgressBar? = null
    private var expandedActionsRow: LinearLayout? = null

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

            val anyMoving = springX.step(dtSec) or
                springY.step(dtSec) or
                springW.step(dtSec) or
                springH.step(dtSec) or
                springR.step(dtSec) or
                springAlpha.step(dtSec) or
                springPress.step(dtSec) or
                springDragX.step(dtSec) or
                springDragY.step(dtSec)

            applyCurrentGeometryToViews()

            if (!anyMoving) {
                choreographerRunning = false
                lastFrameNs = 0L
                onSpringsSettled()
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
        applySpringPreset()
        if (!newConfig.enabled) {
            expanded = false
            removeWindowImmediate()
            return
        }
        val item = currentPrimary
        if (item != null && screenOn && !landscapeHidden) {
            bindItemContent(item)
            recomputeTargets(immediate = false)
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
            if (expanded) {
                expanded = false
            }
            if (windowAttached) {
                rootFrame?.visibility = View.GONE
            }
            compactWave?.setState(0xFF60A5FA.toInt(), isPlaying = false, isScreenOn = false)
        } else if (!prevVisible && currentPrimary != null && config.enabled) {
            bindItemContent(currentPrimary!!)
            recomputeTargets(immediate = true)
            scheduleLiveTickIfNeeded(currentPrimary!!)
        } else if (isLocked && currentPrimary?.isSensitive == true) {
            bindItemContent(currentPrimary!!)
        }
    }

    fun onActiveStateChanged(primary: IslandItem?, count: Int) {
        val prevId = currentPrimary?.id
        currentPrimary = primary
        currentCount = count

        if (primary == null || !config.enabled) {
            expanded = false
            mainHandler.removeCallbacks(liveTickRunnable)
            if (windowAttached) {
                animateHide()
            }
            scheduleNextExpiry(0L)
            return
        }

        if (prevId != null && prevId != primary.id && expanded) {
            // Item changed while expanded: smoothly keep expanded or collapse transient alerts
            if (primary.moduleType == ModuleType.SYSTEM_STATE || primary.moduleType == ModuleType.PREVIEW) {
                expanded = false
            }
        }

        if (screenOn && !landscapeHidden) {
            bindItemContent(primary)
            recomputeTargets(immediate = !windowAttached)
            scheduleLiveTickIfNeeded(primary)
        }
        scheduleNextExpiry(stateManager.earliestExpiry())
    }

    fun destroy() {
        mainHandler.removeCallbacksAndMessages(null)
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

    private fun applySpringPreset() {
        val (k, z) = SpringFloat.springPresetParams(config.springPreset)
        springX.configure(k, z)
        springY.configure(k, z)
        springW.configure(k, z)
        springH.configure(k, z)
        springR.configure(k, z)
        springAlpha.configure(320f, 1.0f)
        springDragX.configure(320f, 0.88f)
        springDragY.configure(300f, 0.86f)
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
                        springPress.setTarget(0.965f, isReducedMotion())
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
                        springPress.setTarget(0.965f, isReducedMotion())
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
                                val nextY = if (dy > 0f) SpringFloat.rubberband(dy, dpF(88f)) else dy.coerceAtLeast(-dpF(90f))
                                springDragY.snapTo(nextY)
                                springDragX.snapTo(SpringFloat.rubberband(dx, dpF(60f)))
                            } else {
                                springDragX.snapTo(SpringFloat.rubberband(dx, dpF(84f)))
                                springDragY.snapTo(if (dy > 0f) SpringFloat.rubberband(dy, dpF(40f)) else 0f)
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
                                springDragX.velocity = vx
                                springDragY.velocity = vy
                                springDragX.setTarget(0f, isReducedMotion())
                                springDragY.setTarget(0f, isReducedMotion())
                                if (abs(dx) > dpF(42f) || abs(vx) > 700f) {
                                    triggerHaptic(this)
                                    val p = currentPrimary
                                    if (p != null && p.expiresAtMs > 0L && currentCount <= 1) {
                                        stateManager.remove(p.id)
                                    } else {
                                        stateManager.cycleNext(dx < 0f)
                                    }
                                } else if (dy > dpF(28f) || vy > 600f) {
                                    triggerHaptic(this)
                                    setExpanded(true)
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
            setPadding(dp(10), 0, dp(10), 0)
        }
        val icon = RoundedIconView(context)
        val iconLp = LinearLayout.LayoutParams(dp(20), dp(20)).apply {
            marginEnd = dp(7)
        }
        val title = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val titleLp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

        val badge = TextView(context).apply {
            setTextColor(0xFF93C5FD.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            fontFeatureSettings = "tnum"
            maxLines = 1
            visibility = View.GONE
        }
        val badgeLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(6)
        }

        val wave = WaveformView(context).apply {
            visibility = View.GONE
        }
        val waveLp = LinearLayout.LayoutParams(dp(20), dp(14)).apply {
            marginStart = dp(6)
        }

        row.addView(icon, iconLp)
        row.addView(title, titleLp)
        row.addView(badge, badgeLp)
        row.addView(wave, waveLp)

        parent.addView(row, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        compactRow = row
        compactIcon = icon
        compactTitle = title
        compactBadge = badge
        compactWave = wave
    }

    private fun buildExpandedLayout(parent: FrameLayout) {
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            visibility = View.GONE
            alpha = 0f
        }

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val icon = RoundedIconView(context)
        val iconLp = LinearLayout.LayoutParams(dp(44), dp(44)).apply {
            marginEnd = dp(12)
        }

        val textCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val textColLp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

        val title = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val sub = TextView(context).apply {
            setTextColor(0xB8FFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        textCol.addView(title)
        textCol.addView(sub)

        val metaBadge = TextView(context).apply {
            setTextColor(0xFF93C5FD.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            fontFeatureSettings = "tnum"
            maxLines = 1
            visibility = View.GONE
        }
        val metaLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(8)
        }

        headerRow.addView(icon, iconLp)
        headerRow.addView(textCol, textColLp)
        headerRow.addView(metaBadge, metaLp)
        col.addView(headerRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }
        val progLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(6)).apply {
            topMargin = dp(12)
        }
        col.addView(progress, progLp)

        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            visibility = View.GONE
        }
        val actLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(12)
        }
        col.addView(actions, actLp)

        parent.addView(col, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        expandedCol = col
        expandedIcon = icon
        expandedTitle = title
        expandedSubtitle = sub
        expandedMetaBadge = metaBadge
        expandedProgress = progress
        expandedActionsRow = actions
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

        compactIcon?.setContent(item.icon, item.accentColor, circle = item.moduleType != ModuleType.MEDIA)
        compactTitle?.text = dispTitle

        if (item.moduleType == ModuleType.MEDIA) {
            compactWave?.visibility = View.VISIBLE
            compactWave?.setState(item.accentColor, item.isPlaying, screenOn)
            compactBadge?.visibility = View.GONE
        } else {
            compactWave?.setState(item.accentColor, isPlaying = false, isScreenOn = false)
            compactWave?.visibility = View.GONE
            updateDynamicTextAndProgress(item)
        }

        expandedIcon?.setContent(item.icon, item.accentColor, circle = false)
        expandedTitle?.text = dispTitle
        expandedSubtitle?.text = dispSub
        expandedSubtitle?.visibility = if (dispSub.isBlank()) View.GONE else View.VISIBLE
        expandedMetaBadge?.setTextColor(item.accentColor)

        if (item.progress in 0..item.progressMax && (item.moduleType != ModuleType.MEDIA || config.mediaShowProgress)) {
            expandedProgress?.visibility = View.VISIBLE
            expandedProgress?.max = item.progressMax.coerceAtLeast(1)
            expandedProgress?.progress = item.progress
        } else {
            expandedProgress?.visibility = View.GONE
        }

        rebuildActionButtons(item, maskSensitive)

        capsuleBg?.update(
            cornerRadiusPx = springR.value,
            glassyStyle = config.capsuleStyle == 1,
            accentColor = item.accentColor,
            density = density,
        )
    }

    private fun updateDynamicTextAndProgress(item: IslandItem) {
        if (item.chronometerBaseElapsedMs > 0L) {
            val formatted = formatChronometer(item.chronometerBaseElapsedMs, item.isCountDown)
            compactBadge?.visibility = View.VISIBLE
            compactBadge?.text = formatted
            compactBadge?.setTextColor(item.accentColor)
            expandedMetaBadge?.visibility = View.VISIBLE
            expandedMetaBadge?.text = formatted
        } else if (item.badgeText.isNotBlank() && item.moduleType != ModuleType.MEDIA) {
            compactBadge?.visibility = View.VISIBLE
            compactBadge?.text = item.badgeText
            compactBadge?.setTextColor(item.accentColor)
            expandedMetaBadge?.visibility = View.VISIBLE
            expandedMetaBadge?.text = item.badgeText
        } else {
            compactBadge?.visibility = View.GONE
            expandedMetaBadge?.visibility = View.GONE
        }

        if (expanded && item.moduleType == ModuleType.MEDIA && config.mediaShowProgress && item.mediaController != null) {
            try {
                val st = item.mediaController.playbackState
                val dur = item.mediaController.metadata?.getLong(android.media.MediaMetadata.METADATA_KEY_DURATION) ?: 0L
                if (st != null && dur > 0L) {
                    val elapsedSinceUpdate = if (st.state == android.media.session.PlaybackState.STATE_PLAYING && st.lastPositionUpdateTime > 0) {
                        ((SystemClock.elapsedRealtime() - st.lastPositionUpdateTime) * st.playbackSpeed).toLong()
                    } else 0L
                    val curPos = (st.position + elapsedSinceUpdate).coerceIn(0L, dur)
                    expandedProgress?.visibility = View.VISIBLE
                    expandedProgress?.max = 100
                    expandedProgress?.progress = ((curPos * 100L) / dur).toInt()
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun rebuildActionButtons(item: IslandItem, maskSensitive: Boolean) {
        val row = expandedActionsRow ?: return
        row.removeAllViews()
        val acts = if (maskSensitive) emptyList() else item.actions
        if (acts.isEmpty() && item.expiresAtMs == 0L && item.contentIntent == null) {
            row.visibility = View.GONE
            return
        }
        row.visibility = View.VISIBLE

        for (act in acts) {
            row.addView(makeActionChip(act.label, item.accentColor) {
                handleActionClick(item, act)
            })
        }
        if (item.contentIntent != null && item.moduleType != ModuleType.MEDIA) {
            row.addView(makeActionChip("打开", 0xFF34D399.toInt()) {
                launchPrimaryIntent()
            })
        }
        if (item.expiresAtMs > 0L || item.moduleType == ModuleType.PREVIEW) {
            row.addView(makeActionChip("收起", 0xFF9CA3AF.toInt()) {
                stateManager.remove(item.id)
            })
        }
    }

    private fun makeActionChip(label: String, accentColor: Int, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = dpF(14f)
                setColor(0x24FFFFFF)
                setStroke(1, accentColor and 0x55FFFFFF)
            }
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(8)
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
            recomputeTargets(immediate = false)
        }
    }

    private fun recomputeTargets(immediate: Boolean) {
        ensureViewsCreated()
        val item = currentPrimary ?: return
        val screenW = context.resources.displayMetrics.widthPixels

        val pillW = dp(config.pillWidthDp).coerceAtMost(screenW - dp(16))
        val pillH = dp(config.pillHeightDp)
        val rawPillX = when (config.cutoutPreset) {
            0 -> dp(12) + dp(config.offsetXdp)
            2 -> screenW - dp(12) - pillW + dp(config.offsetXdp)
            else -> (screenW - pillW) / 2 + dp(config.offsetXdp)
        }
        val pillX = rawPillX.coerceIn(dp(4), (screenW - pillW - dp(4)).coerceAtLeast(dp(4)))
        val pillY = dp(config.offsetYdp)

        val expW = minOf(dp(348), screenW - dp(20))
        val hasProgress = item.progress in 0..item.progressMax && (item.moduleType != ModuleType.MEDIA || config.mediaShowProgress)
        val hasActions = item.actions.isNotEmpty() || item.expiresAtMs > 0L || item.contentIntent != null
        val expH = dp(
            82 +
                (if (hasProgress) 18 else 0) +
                (if (hasActions) 44 else 0)
        )
        val pillCenterX = pillX + pillW / 2
        val expX = (pillCenterX - expW / 2).coerceIn(dp(10), (screenW - expW - dp(10)).coerceAtLeast(dp(10)))
        val expY = pillY

        compactBoundW = pillW
        compactBoundH = pillH

        val minX = minOf(pillX, expX)
        val maxRight = maxOf(pillX + pillW, expX + expW)
        expandedBoundX = minX
        expandedBoundY = pillY
        expandedBoundW = maxRight - minX
        expandedBoundH = maxOf(pillH, expH) + dp(20)

        val targetX = (if (expanded) expX else pillX).toFloat()
        val targetY = (if (expanded) expY else pillY).toFloat()
        val targetW = (if (expanded) expW else pillW).toFloat()
        val targetH = (if (expanded) expH else pillH).toFloat()
        val targetR = if (expanded) dpF(config.expandedRadiusDp.toFloat()) else pillH * 0.5f

        val snap = immediate || isReducedMotion()
        val wasAttached = windowAttached

        if (!wasAttached) {
            springX.snapTo(targetX)
            springY.snapTo(targetY)
            springW.snapTo(targetW)
            springH.snapTo(targetH)
            springR.snapTo(targetR)
            springAlpha.snapTo(if (snap) 1f else 0.01f)
            springPress.snapTo(1f)
            springDragX.snapTo(0f)
            springDragY.snapTo(0f)
            attachWindow(
                x = if (expanded) expandedBoundX else pillX,
                y = pillY,
                w = if (expanded) expandedBoundW else pillW,
                h = if (expanded) expandedBoundH else pillH,
            )
            if (!snap) {
                springAlpha.setTarget(1f, false)
            }
        } else if (expanded || !snap) {
            // Enlarge outer window container BEFORE spring animates so SurfaceFlinger never clips or thrashes mid-flight
            ensureExpandedWindowEnvelope()
        }

        if (snap) {
            springX.snapTo(targetX)
            springY.snapTo(targetY)
            springW.snapTo(targetW)
            springH.snapTo(targetH)
            springR.snapTo(targetR)
            springAlpha.snapTo(1f)
            applyCurrentGeometryToViews()
            onSpringsSettled()
        } else {
            springX.setTarget(targetX, false)
            springY.setTarget(targetY, false)
            springW.setTarget(targetW, false)
            springH.setTarget(targetH, false)
            springR.setTarget(targetR, false)
            springAlpha.setTarget(1f, false)
            startChoreographer()
        }
    }

    private fun animateHide() {
        val snap = isReducedMotion()
        if (snap) {
            removeWindowImmediate()
            return
        }
        val pillW = dp(config.pillWidthDp).toFloat()
        val pillH = dp(config.pillHeightDp).toFloat()
        springW.setTarget((pillW * 0.65f), false)
        springH.setTarget((pillH * 0.65f), false)
        springAlpha.setTarget(0f, false)
        startChoreographer()
    }

    private fun ensureExpandedWindowEnvelope() {
        val lp = winParams ?: return
        val rf = rootFrame ?: return
        if (!windowAttached) return
        if (!animatingOrExpandedMode ||
            lp.x != expandedBoundX || lp.y != expandedBoundY ||
            lp.width != expandedBoundW || lp.height != expandedBoundH
        ) {
            animatingOrExpandedMode = true
            lp.x = expandedBoundX
            lp.y = expandedBoundY
            lp.width = expandedBoundW
            lp.height = expandedBoundH
            try {
                windowManager.updateViewLayout(rf, lp)
            } catch (_: Throwable) {
            }
        }
    }

    private fun shrinkWindowToCompactIfSettled() {
        val lp = winParams ?: return
        val rf = rootFrame ?: return
        if (!windowAttached || expanded || currentPrimary == null) return
        val cx = springX.value.roundToInt()
        val cy = springY.value.roundToInt()
        animatingOrExpandedMode = false
        lp.x = cx
        lp.y = cy
        lp.width = compactBoundW
        lp.height = compactBoundH
        capsuleFrame?.translationX = 0f
        capsuleFrame?.translationY = 0f
        try {
            windowManager.updateViewLayout(rf, lp)
        } catch (_: Throwable) {
        }
    }

    private fun onSpringsSettled() {
        if (currentPrimary == null || !config.enabled || springAlpha.value <= 0.02f) {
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

        val cw = springW.value.roundToInt().coerceAtLeast(dp(24))
        val ch = springH.value.roundToInt().coerceAtLeast(dp(20))
        val capLp = cap.layoutParams as FrameLayout.LayoutParams
        if (capLp.width != cw || capLp.height != ch) {
            capLp.width = cw
            capLp.height = ch
            cap.layoutParams = capLp
        }

        val originX = if (animatingOrExpandedMode) lp.x.toFloat() else springX.value
        val originY = if (animatingOrExpandedMode) lp.y.toFloat() else springY.value
        cap.translationX = (springX.value - originX) + springDragX.value
        cap.translationY = (springY.value - originY) + springDragY.value
        cap.scaleX = springPress.value
        cap.scaleY = springPress.value
        cap.alpha = springAlpha.value.coerceIn(0f, 1f)

        val itemAccent = currentPrimary?.accentColor ?: 0xFF60A5FA.toInt()
        capsuleBg?.update(
            cornerRadiusPx = springR.value,
            glassyStyle = config.capsuleStyle == 1,
            accentColor = itemAccent,
            density = density,
        )

        // Smooth cross-fade between compact and expanded internal content based on width progress
        val expW = dp(348).toFloat().coerceAtLeast(compactBoundW + 1f)
        val frac = ((cw - compactBoundW) / (expW - compactBoundW).coerceAtLeast(1f)).coerceIn(0f, 1f)
        if (frac < 0.35f) {
            compactRow?.visibility = View.VISIBLE
            compactRow?.alpha = (1f - frac / 0.35f).coerceIn(0f, 1f)
            expandedCol?.visibility = View.GONE
        } else {
            compactRow?.visibility = View.GONE
            expandedCol?.visibility = View.VISIBLE
            expandedCol?.alpha = ((frac - 0.35f) / 0.65f).coerceIn(0f, 1f)
        }
    }

    private fun attachWindow(x: Int, y: Int, w: Int, h: Int) {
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

        animatingOrExpandedMode = expanded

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
        val totalSec = diffMs / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
    }

    private fun dp(v: Int): Int = (v * density).roundToInt()
    private fun dpF(v: Float): Float = v * density
}
