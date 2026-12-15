package com.lulucsy.annotation

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import kotlin.math.max
import kotlin.math.roundToInt

class OverlayService : Service() {
    private lateinit var overlayContext: Context
    private lateinit var windows: WindowManager
    private lateinit var board: DrawingOverlayView
    private lateinit var toolbar: AnnotationToolbar
    private lateinit var ball: FloatingBall
    private lateinit var canvasParams: WindowManager.LayoutParams
    private lateinit var toolbarParams: WindowManager.LayoutParams
    private lateinit var ballParams: WindowManager.LayoutParams
    private var expanded = false
    private var startError: String? = null
    private var drawing = true
    private var leftSide = false
    private var verticalPosition = 0.42f
    private var docked = false
    private var toolbarVertical = false
    private var toolbarXFraction: Float? = null
    private var toolbarYFraction: Float? = null
    private val toolbarPositionPrefs get() = getSharedPreferences("toolbar_position", MODE_PRIVATE)
    private val positionedArea = Rect()
    private var ballMotion: ValueAnimator? = null
    private val ballSize get() = overlayContext.dp(44)
    private val notifications get() = getSystemService(NotificationManager::class.java)
    private val idleBall = Runnable {
        if (!ball.isAttachedToWindow || ball.isPressed) return@Runnable
        docked = true
        ball.animate().alpha(0.45f).setDuration(180).start()
        moveBall(safeArea(), spring = false)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        overlayContext = if (Build.VERSION.SDK_INT >= 30) {
            val display = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
            createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        } else this
        windows = overlayContext.getSystemService(WindowManager::class.java)
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "悬浮标注", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this)) {
            startError = "请开启悬浮窗权限后重试"
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            if (!running) {
                if (Build.VERSION.SDK_INT >= 34) {
                    startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                } else startForeground(NOTIFICATION_ID, notification())
                initializeWindows()
                windows.addView(ball, ballParams)
                scheduleIdle()
                publishRunning(true)
            }
            if (intent?.action == TOGGLE) toggleBoard()
        } catch (error: SecurityException) {
            failStart("系统拒绝了悬浮球启动请求", error)
        } catch (error: WindowManager.BadTokenException) {
            failStart("系统无法显示悬浮球，请重新进入应用后重试", error)
        } catch (error: IllegalStateException) {
            failStart("请在应用可见时开启悬浮球", error)
        }
        return START_NOT_STICKY
    }

    private fun failStart(message: String, error: RuntimeException) {
        startError = message
        Log.w("OverlayService", message, error)
        stopSelf()
    }

    private fun window(width: Int, height: Int, alignment: Int) = WindowManager.LayoutParams(
        width, height, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        BASE_FLAGS, PixelFormat.TRANSLUCENT
    ).apply {
        gravity = alignment
        if (Build.VERSION.SDK_INT >= 30) {
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= 28) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    @Suppress("DEPRECATION")
    private fun safeArea(): Rect {
        if (Build.VERSION.SDK_INT >= 30) {
            val metrics = windows.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            return Rect(
                insets.left, insets.top, metrics.bounds.width() - insets.right,
                metrics.bounds.height() - insets.bottom
            )
        }
        val real = android.graphics.Point()
        val usable = android.graphics.Point()
        windows.defaultDisplay.getRealSize(real)
        windows.defaultDisplay.getSize(usable)
        // A small overlay in the middle of the display reports zero stable
        // insets on older Android versions, even with a visible status bar.
        val rootInsets = if (::board.isInitialized && board.isAttachedToWindow) board.rootWindowInsets
            else if (::ball.isInitialized) ball.rootWindowInsets else null
        val visible = Rect()
        if (::ball.isInitialized && ball.isAttachedToWindow) ball.getWindowVisibleDisplayFrame(visible)
        val cutoutInsets = if (Build.VERSION.SDK_INT >= 28) {
            rootInsets?.displayCutout?.let {
                Rect(it.safeInsetLeft, it.safeInsetTop, it.safeInsetRight, it.safeInsetBottom)
            }
        } else null
        val top = maxOf(rootInsets?.stableInsetTop ?: 0, cutoutInsets?.top ?: 0,
            if (visible.isEmpty) overlayContext.dp(24) else visible.top)
        val left = maxOf(rootInsets?.stableInsetLeft ?: 0, cutoutInsets?.left ?: 0, visible.left)
        val right = maxOf(rootInsets?.stableInsetRight ?: 0, cutoutInsets?.right ?: 0,
            if (visible.isEmpty) real.x - usable.x else real.x - visible.right)
        val bottom = maxOf(rootInsets?.stableInsetBottom ?: 0, cutoutInsets?.bottom ?: 0,
            if (visible.isEmpty) real.y - usable.y else real.y - visible.bottom)
        return Rect(left, top, minOf(real.x - right, left + usable.x), minOf(real.y - bottom, usable.y))
    }

    // Drag coordinates use the physical left edge in every locale.
    @SuppressLint("RtlHardcoded")
    private fun initializeWindows() {
        board = DrawingOverlayView(overlayContext)
        toolbar = AnnotationToolbar(overlayContext, board, { setDrawing(!drawing) }, ::hideBoard)
        board.onHistoryChanged = toolbar::refresh
        board.onStartGesture = toolbar::dismissForDrawing
        canvasParams = window(-1, -1, Gravity.TOP or Gravity.LEFT).apply {
            title = "标注画布"
        }
        toolbarParams = window(-2, -2, Gravity.TOP or Gravity.LEFT).apply {
            title = "标注工具栏"
            flags = flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        }
        if (toolbarPositionPrefs.contains("x") && toolbarPositionPrefs.contains("y")) {
            toolbarXFraction = toolbarPositionPrefs.getFloat("x", 0.5f).coerceIn(0f, 1f)
            toolbarYFraction = toolbarPositionPrefs.getFloat("y", 0f).coerceIn(0f, 1f)
        }
        toolbarVertical = toolbarPositionPrefs.getBoolean("vertical", false)
        toolbar.onGeometryChanged = { positionToolbar(positionedArea) }
        toolbar.onRotate = {
            toolbar.closePanel()
            toolbarVertical = !toolbarVertical
            toolbarPositionPrefs.edit().putBoolean("vertical", toolbarVertical).apply()
            positionToolbar(positionedArea)
        }
        installToolbarDrag()
        ballParams = window(ballSize, ballSize, Gravity.TOP or Gravity.LEFT).apply {
            title = "标注悬浮球"
            flags = flags or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        }
        ball = FloatingBall(overlayContext).apply {
            contentDescription = "打开或收起悬浮画板"
            overlayClick { toggleBoard() }
            installDrag(this)
        }
        ball.setOnApplyWindowInsetsListener { _, insets ->
            ball.post {
                if (ball.isAttachedToWindow && safeArea() != positionedArea) positionWindows()
            }
            insets
        }
        positionWindows()
    }

    private fun setDrawing(value: Boolean) {
        drawing = value
        toolbar.closePanel()
        updateCanvasMode()
        if (board.isAttachedToWindow) windows.updateViewLayout(board, canvasParams)
        toolbar.refresh()
    }

    private fun updateCanvasMode() {
        board.drawingEnabled = drawing
        canvasParams.flags = BASE_FLAGS or if (drawing) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        // Android 12+ evaluates the window alpha, even for fully transparent canvas pixels.
        canvasParams.alpha = if (!drawing && Build.VERSION.SDK_INT >= 31) {
            val maximum = overlayContext.getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch
            (maximum - 0.01f).coerceIn(0f, 1f)
        } else 1f
    }

    private fun toggleBoard() {
        if (expanded) {
            hideBoard()
            return
        }
        try {
            wakeBall()
            remove(ball)
            updateCanvasMode()
            windows.addView(board, canvasParams)
            positionWindows()
            windows.addView(ball, ballParams)
            // Keep the controls usable even if the strip is dragged across the floating ball.
            windows.addView(toolbar, toolbarParams)
            scheduleIdle()
            expanded = true
            updateNotification()
        } catch (_: SecurityException) {
            stopSelf()
        } catch (_: WindowManager.BadTokenException) {
            stopSelf()
        }
    }

    private fun hideBoard() {
        toolbar.closePanel()
        board.cancelStroke()
        remove(toolbar)
        remove(board)
        expanded = false
        updateNotification()
    }

    private fun positionWindows() {
        val area = safeArea()
        positionedArea.set(area)
        ballMotion?.cancel()
        ballParams.x = targetBallX(area)
        ballParams.y = targetBallY(area)
        positionToolbar(area)
        if (ball.isAttachedToWindow) windows.updateViewLayout(ball, ballParams)
    }

    private fun positionToolbar(area: Rect) {
        val size = toolbar.fit(area, toolbarVertical)
        val xRange = max(0, area.width() - size.width)
        val yRange = max(0, area.height() - size.height)
        val x = area.left + (xRange * (toolbarXFraction ?: 0.5f)).roundToInt()
        val ballX = edgeBallX(area)
        val ballY = targetBallY(area)
        val overlaps = ballX < x + size.width && ballX + ballSize > x &&
            ballY < area.top + size.height && ballY + ballSize > area.top
        val y = toolbarYFraction?.let { area.top + (yRange * it).roundToInt() }
            ?: if (overlaps) minOf(area.top + yRange, ballY + ballSize + overlayContext.dp(8)) else area.top
        val bounds = toolbar.windowBounds(area, Rect(x, y, x + size.width, y + size.height))
        if (toolbarParams.x != bounds.left || toolbarParams.y != bounds.top ||
            toolbarParams.width != bounds.width() || toolbarParams.height != bounds.height()) {
            toolbarParams.x = bounds.left
            toolbarParams.y = bounds.top
            toolbarParams.width = bounds.width()
            toolbarParams.height = bounds.height()
            if (toolbar.isAttachedToWindow) windows.updateViewLayout(toolbar, toolbarParams)
        }
    }

    private fun installToolbarDrag() {
        var originX = 0
        var originY = 0
        toolbar.capsule.onStartDrag = {
            // Read the visible strip's origin before its panel disappears.
            originX = toolbarParams.x + toolbar.stripX()
            originY = toolbarParams.y + toolbar.stripY()
            toolbar.closePanel()
        }
        toolbar.capsule.onDrag = { dx, dy ->
            val area = positionedArea
            val xRange = max(0, area.width() - toolbarParams.width)
            val yRange = max(0, area.height() - toolbarParams.height)
            val x = (originX + dx).coerceIn(area.left, area.left + xRange)
            val y = (originY + dy).coerceIn(area.top, area.top + yRange)
            // Don't lose the other orientation's anchor if this screen just fits the strip.
            if (xRange > 0) toolbarXFraction = (x - area.left).toFloat() / xRange
            if (yRange > 0) toolbarYFraction = (y - area.top).toFloat() / yRange
            if (toolbarParams.x != x || toolbarParams.y != y) {
                toolbarParams.x = x
                toolbarParams.y = y
                if (toolbar.isAttachedToWindow) windows.updateViewLayout(toolbar, toolbarParams)
            }
        }
        toolbar.capsule.onEndDrag = {
            toolbarPositionPrefs.edit()
                .putFloat("x", toolbarXFraction ?: 0.5f)
                .putFloat("y", toolbarYFraction ?: 0f).apply()
        }
    }

    private fun edgeBallX(area: Rect) = if (leftSide) area.left else max(area.left, area.right - ballSize)

    private fun targetBallX(area: Rect): Int {
        val edge = edgeBallX(area)
        val inset = if (docked) (ballSize * 0.3f).roundToInt() else 0
        return edge + if (leftSide) -inset else inset
    }

    private fun targetBallY(area: Rect) =
        area.top + (max(0, area.height() - ballSize) * verticalPosition).roundToInt()

    private fun scheduleIdle() {
        ball.removeCallbacks(idleBall)
        ball.postDelayed(idleBall, 3000)
    }

    private fun wakeBall() {
        ball.removeCallbacks(idleBall)
        ballMotion?.cancel()
        if (docked) {
            docked = false
            ball.animate().cancel()
            ball.alpha = 1f
            ballParams.x = edgeBallX(safeArea())
            if (ball.isAttachedToWindow) windows.updateViewLayout(ball, ballParams)
        }
    }

    private fun moveBall(area: Rect, spring: Boolean) {
        ballMotion?.cancel()
        val fromX = ballParams.x
        val fromY = ballParams.y
        val toX = targetBallX(area)
        val toY = targetBallY(area)
        if (fromX == toX && fromY == toY) return
        ballMotion = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (spring) 270 else 180
            interpolator = if (spring) OvershootInterpolator(1.12f) else DecelerateInterpolator()
            addUpdateListener { animation ->
                val progress = animation.animatedValue as Float
                ballParams.x = (fromX + (toX - fromX) * progress).roundToInt()
                ballParams.y = (fromY + (toY - fromY) * progress).roundToInt()
                if (ball.isAttachedToWindow) windows.updateViewLayout(ball, ballParams)
            }
            start()
        }
    }

    @Suppress("DEPRECATION")
    private fun screenWidth(): Int {
        if (Build.VERSION.SDK_INT >= 30) return windows.currentWindowMetrics.bounds.width()
        val size = android.graphics.Point()
        windows.defaultDisplay.getRealSize(size)
        return size.x
    }

    private fun installDrag(view: View) {
        val slop = ViewConfiguration.get(overlayContext).scaledTouchSlop
        var startX = 0f
        var startY = 0f
        var originX = 0
        var originY = 0
        var dragging = false
        var pointer = MotionEvent.INVALID_POINTER_ID
        var bounds = Rect()
        view.setOnTouchListener { target, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    wakeBall()
                    pointer = event.getPointerId(0)
                    bounds = safeArea()
                    startX = event.rawX
                    startY = event.rawY
                    originX = ballParams.x
                    originY = ballParams.y
                    dragging = false
                    target.isPressed = true
                }
                MotionEvent.ACTION_MOVE -> {
                    val index = event.findPointerIndex(pointer)
                    if (index == 0) {
                        val dx = event.rawX - startX
                        val dy = event.rawY - startY
                        if (!dragging && dx * dx + dy * dy > slop * slop) {
                            dragging = true
                            target.isPressed = false
                        }
                        if (dragging) {
                            ballParams.x = (originX + dx.roundToInt()).coerceIn(
                                bounds.left, max(bounds.left, bounds.right - ballSize)
                            )
                            ballParams.y = (originY + dy.roundToInt()).coerceIn(
                                bounds.top, max(bounds.top, bounds.bottom - ballSize)
                            )
                            windows.updateViewLayout(target, ballParams)
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                    val cancelled = event.actionMasked == MotionEvent.ACTION_CANCEL
                    if (pointer != MotionEvent.INVALID_POINTER_ID &&
                        (cancelled || event.getPointerId(event.actionIndex) == pointer)
                    ) {
                        target.isPressed = false
                        pointer = MotionEvent.INVALID_POINTER_ID
                        if (dragging) {
                            val area = safeArea()
                            leftSide = ballParams.x + ballSize / 2 < area.centerX()
                            verticalPosition = ((ballParams.y - area.top).toFloat() /
                                max(1, area.height() - ballSize)).coerceIn(0f, 1f)
                            positionToolbar(area)
                            moveBall(area, spring = true)
                        } else {
                            if (!cancelled && event.actionMasked == MotionEvent.ACTION_UP) target.performClick()
                            moveBall(safeArea(), spring = true)
                        }
                        scheduleIdle()
                    }
                }
            }
            true
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::ball.isInitialized) ball.post { if (ball.isAttachedToWindow) positionWindows() }
    }

    private fun notification(): Notification {
        val immutable = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val activity = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), immutable)
        val toggle = PendingIntent.getService(this, 1, Intent(this, OverlayService::class.java).setAction(TOGGLE), immutable)
        val stop = PendingIntent.getService(this, 2, Intent(this, OverlayService::class.java).setAction(STOP), immutable)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_brush)
            .setContentTitle("全局悬浮标注")
            .setContentText(if (expanded) "画板已打开" else "悬浮球待机中")
            .setContentIntent(activity)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, if (expanded) "收起画板" else "打开画板", toggle).build())
            .addAction(Notification.Action.Builder(null, "退出", stop).build())
            .build()
    }

    private fun updateNotification() = notifications.notify(NOTIFICATION_ID, notification())

    private fun remove(view: View) {
        if (view.isAttachedToWindow || view.parent != null) windows.removeViewImmediate(view)
    }

    private fun publishRunning(value: Boolean) {
        running = value
        val event = Intent(STATE_CHANGED).setPackage(packageName)
        startError?.let { event.putExtra(START_ERROR, it) }
        sendBroadcast(event)
    }

    override fun onDestroy() {
        if (::ball.isInitialized) {
            ball.removeCallbacks(idleBall)
            ballMotion?.cancel()
            ball.animate().cancel()
            remove(ball)
            remove(toolbar)
            remove(board)
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        publishRunning(false)
        super.onDestroy()
    }

    companion object {
        internal const val START_ERROR = "start_error"
        internal const val STATE_CHANGED = "com.lulucsy.annotation.STATE_CHANGED"
        private const val TOGGLE = "com.lulucsy.annotation.TOGGLE"
        private const val STOP = "com.lulucsy.annotation.STOP"
        private const val CHANNEL = "overlay"
        private const val NOTIFICATION_ID = 1
        private const val BASE_FLAGS = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        internal var running = false
            private set

    }
}
