package com.lulucsy.annotation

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
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max
import kotlin.math.roundToInt

class OverlayService : Service() {
    private lateinit var overlayContext: Context
    private lateinit var windows: WindowManager
    private lateinit var board: DrawingOverlayView
    private lateinit var toolbar: LinearLayout
    private lateinit var controls: HorizontalScrollView
    private lateinit var panel: HorizontalScrollView
    private lateinit var ball: TextView
    private lateinit var modeButton: TextView
    private lateinit var penButton: TextView
    private lateinit var colorButton: TextView
    private lateinit var eraserButton: TextView
    private lateinit var undoButton: TextView
    private lateinit var clearButton: TextView
    private lateinit var canvasParams: WindowManager.LayoutParams
    private lateinit var toolbarParams: WindowManager.LayoutParams
    private lateinit var ballParams: WindowManager.LayoutParams
    private var expanded = false
    private var drawing = true
    private var penTool = Tool.PEN
    private var openPanel: Panel? = null
    private var leftSide = false
    private var verticalPosition = 0.42f
    private val ballSize get() = overlayContext.dp(48)
    private val notifications get() = getSystemService(NotificationManager::class.java)

    private enum class Panel { PEN, COLOR, ERASER }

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
        if (intent?.action == STOP || !Settings.canDrawOverlays(this)) {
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
                publishRunning(true)
            }
            if (intent?.action == TOGGLE) toggleBoard()
        } catch (_: SecurityException) {
            stopSelf()
        } catch (_: WindowManager.BadTokenException) {
            stopSelf()
        }
        return START_NOT_STICKY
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
        val rootInsets = if (::ball.isInitialized) ball.rootWindowInsets else null
        val cutoutInsets = if (Build.VERSION.SDK_INT >= 28) {
            rootInsets?.displayCutout?.let {
                Rect(it.safeInsetLeft, it.safeInsetTop, it.safeInsetRight, it.safeInsetBottom)
            }
        } else null
        val top = max(rootInsets?.stableInsetTop ?: overlayContext.dp(24), cutoutInsets?.top ?: 0)
        val left = max(rootInsets?.stableInsetLeft ?: 0, cutoutInsets?.left ?: 0)
        val right = max(rootInsets?.stableInsetRight ?: (real.x - usable.x), cutoutInsets?.right ?: 0)
        val bottom = max(rootInsets?.stableInsetBottom ?: 0, cutoutInsets?.bottom ?: 0)
        return Rect(left, top, real.x - right, minOf(usable.y, real.y - bottom))
    }

    // Drag coordinates use the physical left edge in every locale.
    @SuppressLint("RtlHardcoded")
    private fun initializeWindows() {
        board = DrawingOverlayView(overlayContext).apply { onHistoryChanged = ::refreshButtons }
        canvasParams = window(-1, -1, Gravity.TOP or Gravity.LEFT)
        canvasParams.title = "标注画布"
        toolbarParams = window(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        toolbarParams.title = "标注工具栏"
        ballParams = window(ballSize, ballSize, Gravity.TOP or Gravity.LEFT)
        ballParams.title = "标注悬浮球"

        toolbar = LinearLayout(overlayContext).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = overlayContext.rounded(0xEF13243C.toInt(), 17)
            setPadding(overlayContext.dp(4), overlayContext.dp(4), overlayContext.dp(4), overlayContext.dp(4))
        }
        controls = scrollRow()
        panel = scrollRow().apply { visibility = View.GONE }
        toolbar.addView(controls)
        toolbar.addView(panel)

        val row = LinearLayout(overlayContext).apply { gravity = Gravity.CENTER_VERTICAL }
        controls.addView(row)
        modeButton = item("标注", "切换标注或穿透") { setDrawing(!drawing) }
        penButton = item("画笔", "画笔") {
            if (board.tool == Tool.ERASER) {
                board.tool = penTool
                closePanel()
                refreshButtons()
            } else togglePanel(Panel.PEN)
        }.apply { setOnLongClickListener { board.tool = penTool; togglePanel(Panel.PEN); refreshButtons(); true } }
        colorButton = item("●", "选择颜色") { togglePanel(Panel.COLOR) }
        eraserButton = item("橡皮", "橡皮擦") {
            if (board.tool == Tool.ERASER) togglePanel(Panel.ERASER)
            else {
                board.tool = Tool.ERASER
                closePanel()
                refreshButtons()
            }
        }.apply { setOnLongClickListener { board.tool = Tool.ERASER; togglePanel(Panel.ERASER); refreshButtons(); true } }
        undoButton = item("撤回", "撤回上一笔或清屏") { board.undo() }
        clearButton = item("清屏", "清屏") { board.clear() }
        val close = item("收起", "收起画板").apply {
            setOnClickListener { hideBoard() }
            setOnLongClickListener { board.clear(); hideBoard(); true }
        }
        listOf(modeButton, penButton, colorButton, eraserButton, undoButton, clearButton, close)
            .forEach { row.addView(it) }

        ball = item("✓", "打开或收起悬浮画板") { toggleBoard() }.apply {
            textSize = 23f
            background = overlayContext.rounded(0xBA177F80.toInt(), 48)
            installDrag(this)
        }
        ball.setOnApplyWindowInsetsListener { _, insets ->
            ball.post { if (ball.isAttachedToWindow) positionWindows() }
            insets
        }
        positionWindows()
        refreshButtons()
    }

    private fun scrollRow() = HorizontalScrollView(overlayContext).apply {
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
    }

    private fun item(text: String, description: String, action: () -> Unit = {}) = TextView(overlayContext).apply {
        this.text = text
        contentDescription = description
        textSize = 13f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        minHeight = overlayContext.dp(42)
        minWidth = overlayContext.dp(38)
        setPadding(overlayContext.dp(5), 0, overlayContext.dp(5), 0)
        isFocusable = true
        setOnClickListener { action() }
    }

    private fun refreshButtons() {
        modeButton.text = if (drawing) "标注" else "穿透"
        modeButton.contentDescription = if (drawing) "标注模式，切换到穿透" else "穿透模式，切换到标注"
        modeButton.background = overlayContext.rounded(if (drawing) 0xFF157C72.toInt() else 0xFF375A9E.toInt(), 12)
        modeButton.isSelected = true
        penButton.text = if (penTool == Tool.HIGHLIGHTER) "荧光" else "画笔"
        select(penButton, board.tool != Tool.ERASER)
        select(eraserButton, board.tool == Tool.ERASER)
        colorButton.setTextColor(board.inkColor)
        colorButton.background = overlayContext.rounded(0xFFEFF4FD.toInt(), 12)
        colorButton.contentDescription = "选择颜色，当前${PALETTE.first { it.second == board.inkColor }.first}"
        undoButton.isEnabled = board.canUndo
        undoButton.alpha = if (board.canUndo) 1f else 0.38f
        clearButton.isEnabled = board.canClear
        clearButton.alpha = if (board.canClear) 1f else 0.38f
    }

    private fun select(button: View, selected: Boolean) {
        button.isSelected = selected
        button.background = if (selected) overlayContext.rounded(0xFF3D5370.toInt(), 12) else null
    }

    private fun closePanel() {
        openPanel = null
        panel.visibility = View.GONE
        panel.removeAllViews()
    }

    private fun togglePanel(target: Panel) {
        val previous = openPanel
        closePanel()
        if (previous == target) return
        openPanel = target
        val row = LinearLayout(overlayContext).apply { gravity = Gravity.CENTER }
        fun choice(label: String, selected: Boolean, action: () -> Unit) {
            row.addView(item(label, label) { action(); closePanel(); refreshButtons() }.apply {
                select(this, selected)
            })
        }
        when (target) {
            Panel.PEN -> {
                choice("实心", penTool == Tool.PEN) { penTool = Tool.PEN; board.tool = penTool }
                choice("荧光", penTool == Tool.HIGHLIGHTER) { penTool = Tool.HIGHLIGHTER; board.tool = penTool }
                listOf("细" to 2f, "中" to 4f, "粗" to 8f).forEach { (name, width) ->
                    choice(name, board.penWidth == width) { board.penWidth = width }
                }
            }
            Panel.ERASER -> listOf("细" to 10f, "中" to 22f, "粗" to 40f).forEach { (name, width) ->
                choice(name, board.eraserWidth == width) { board.eraserWidth = width }
            }
            Panel.COLOR -> PALETTE.forEach { (name, color) ->
                row.addView(item("●", name) {
                    board.inkColor = color
                    board.tool = penTool
                    closePanel()
                    refreshButtons()
                }.apply {
                    textSize = 19f
                    setTextColor(color)
                    isSelected = board.inkColor == color
                    background = overlayContext.rounded(if (isSelected) Color.WHITE else 0xFFD9E2EE.toInt(), 9).apply {
                        if (isSelected) setStroke(overlayContext.dp(2), 0xFF40CBB9.toInt())
                    }
                    layoutParams = LinearLayout.LayoutParams(overlayContext.dp(32), overlayContext.dp(40)).apply {
                        marginStart = overlayContext.dp(2)
                        marginEnd = overlayContext.dp(2)
                    }
                })
            }
        }
        panel.addView(row)
        panel.visibility = View.VISIBLE
    }

    private fun setDrawing(value: Boolean) {
        drawing = value
        closePanel()
        updateCanvasMode()
        if (board.isAttachedToWindow) windows.updateViewLayout(board, canvasParams)
        refreshButtons()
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
            remove(ball)
            updateCanvasMode()
            windows.addView(board, canvasParams)
            windows.addView(toolbar, toolbarParams)
            windows.addView(ball, ballParams)
            expanded = true
            updateNotification()
        } catch (_: SecurityException) {
            stopSelf()
        } catch (_: WindowManager.BadTokenException) {
            stopSelf()
        }
    }

    private fun hideBoard() {
        closePanel()
        board.cancelStroke()
        remove(toolbar)
        remove(board)
        expanded = false
        updateNotification()
    }

    private fun positionWindows() {
        val area = safeArea()
        ballParams.x = if (leftSide) area.left else max(area.left, area.right - ballSize)
        val range = max(0, area.height() - ballSize)
        ballParams.y = area.top + (range * verticalPosition).roundToInt()
        val maxToolbarWidth = max(overlayContext.dp(48), area.width() - overlayContext.dp(16))
        val contentWidth = minOf(maxToolbarWidth, overlayContext.dp(316)) - overlayContext.dp(8)
        controls.layoutParams = LinearLayout.LayoutParams(contentWidth, -2)
        panel.layoutParams = LinearLayout.LayoutParams(contentWidth, -2)
        val toolbarWidth = contentWidth + overlayContext.dp(8)
        val gap = overlayContext.dp(8)
        val top = area.top + gap
        val toolbarLeft = area.centerX() - toolbarWidth / 2
        val ballOverlaps = ballParams.x < toolbarLeft + toolbarWidth &&
            ballParams.x + ballSize > toolbarLeft &&
            ballParams.y < top + overlayContext.dp(50) && ballParams.y + ballSize > top
        toolbarParams.y = if (ballOverlaps) ballParams.y + ballSize + gap else top
        toolbarParams.x = area.centerX() - screenWidth() / 2
        if (toolbar.isAttachedToWindow) windows.updateViewLayout(toolbar, toolbarParams)
        if (ball.isAttachedToWindow) windows.updateViewLayout(ball, ballParams)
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
                            positionWindows()
                        } else if (!cancelled && event.actionMasked == MotionEvent.ACTION_UP) target.performClick()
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
            .setSmallIcon(R.drawable.ic_annotation)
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
        sendBroadcast(Intent(STATE_CHANGED).setPackage(packageName))
    }

    override fun onDestroy() {
        if (::ball.isInitialized) {
            remove(ball)
            remove(toolbar)
            remove(board)
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        publishRunning(false)
        super.onDestroy()
    }

    companion object {
        internal const val STATE_CHANGED = "com.lulucsy.annotation.STATE_CHANGED"
        private const val TOGGLE = "com.lulucsy.annotation.TOGGLE"
        private const val STOP = "com.lulucsy.annotation.STOP"
        private const val CHANNEL = "overlay"
        private const val NOTIFICATION_ID = 1
        private const val BASE_FLAGS = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        internal var running = false
            private set

        private val PALETTE = listOf(
            "红色" to Color.rgb(232, 49, 69), "蓝色" to Color.rgb(27, 83, 219),
            "黑色" to Color.BLACK, "绿色" to Color.rgb(24, 140, 69),
            "橙色" to Color.rgb(227, 106, 15), "黄色" to Color.rgb(255, 211, 35),
            "紫色" to Color.rgb(137, 61, 205)
        )
    }
}
