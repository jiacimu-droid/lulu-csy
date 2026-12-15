package com.lulucsy.annotation

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.CompoundButton
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

class MainActivity : Activity() {
    private lateinit var controlTitle: TextView
    private lateinit var controlSubtitle: TextView
    private lateinit var permissionDot: View
    private lateinit var permissionStatus: TextView
    private lateinit var permissionEntry: LinearLayout
    private lateinit var permissionEntryLabel: TextView
    private lateinit var permissionChevron: View
    private lateinit var toggle: PaperSwitch
    private var updating = false
    private var startingOverlay = false
    private var resumed = false
    private var startError: String? = null
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            startingOverlay = false
            startError = intent.getStringExtra(OverlayService.START_ERROR)
            refresh()
            offerNotificationPermission()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT < 35) {
            @Suppress("DEPRECATION")
            window.statusBarColor = Color.TRANSPARENT
            @Suppress("DEPRECATION")
            window.navigationBarColor = Color.TRANSPARENT
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        val config = resources.configuration
        val wide = config.screenWidthDp >= 640 && config.screenWidthDp > config.screenHeightDp
        val compact = wide || config.screenHeightDp < 650
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(if (compact) 4 else 14), 0, dp(if (compact) 8 else 26))
        }
        val centered = FrameLayout(this).apply {
            addView(body, FrameLayout.LayoutParams(-1, -1, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        }
        val screen = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(PAPER)
            addView(centered)
        }
        ViewCompat.setOnApplyWindowInsetsListener(screen) { view, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
            windowInsets
        }
        screen.addOnLayoutChangeListener { view, left, _, right, _, _, _, _, _ ->
            val width = minOf(dp(if (wide) 1040 else 800),
                right - left - view.paddingLeft - view.paddingRight).coerceAtLeast(1)
            if (body.layoutParams.width != width) {
                body.layoutParams = (body.layoutParams as FrameLayout.LayoutParams).apply {
                    this.width = width
                }
            }
        }
        setContentView(screen)

        body.addView(header())
        val sheet = PracticeSheet(this)
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val side = dp(if (wide) 22 else ((minOf(config.screenWidthDp, 800) - 520) / 2).coerceAtLeast(22))
            setPadding(side, 0, side, 0)
            addView(strengthRow(sheet.board), spaced(if (compact) 5 else 10))
            addView(controlCard(), spaced(if (compact) 14 else 20))
        }
        if (wide) {
            val columns = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(sheet, LinearLayout.LayoutParams(0, -1, 1f))
                addView(controls, LinearLayout.LayoutParams(0, -2, 1f))
            }
            body.addView(columns, LinearLayout.LayoutParams(-1, -2, 1f))
        } else {
            body.addView(sheet, LinearLayout.LayoutParams(-1, -2, 1f))
            body.addView(controls)
        }
    }

    private fun header() = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(24), 0, dp(16), 0)
        val pencil = icon(R.drawable.ic_launcher_foreground).apply { clearColorFilter() }
        addView(pencil, LinearLayout.LayoutParams(dp(48), dp(48)).apply {
            marginStart = -dp(11)
        })
        addView(label("浮墨", 21, INK, true).apply {
            letterSpacing = 0.05f
            ViewCompat.setAccessibilityHeading(this, true)
        }, LinearLayout.LayoutParams(-2, -2))
        addView(View(this@MainActivity), LinearLayout.LayoutParams(0, 0, 1f))
        val help = label("使用说明", 14, 0xFF5D5A53.toInt(), true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(10), 0, dp(10), 0)
            minimumHeight = dp(48)
            background = ripple(Color.TRANSPARENT, 24, HAIRLINE)
            overlayClick(::showHelp)
        }
        addView(help)
    }

    private fun strengthRow(board: DrawingOverlayView) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(label("智能美字笔", 15, INK, true), LinearLayout.LayoutParams(-2, -2).apply {
            marginStart = dp(5)
            marginEnd = dp(12)
        })
        val beautySelector = BeautySelector(this@MainActivity, board, onChange = board::refreshPractice)
        addView(beautySelector, LinearLayout.LayoutParams(0, dp(54), 1f))
    }

    private fun showHelp() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), 0, dp(24), dp(8))
        }
        val guides = listOf(
            Triple(R.drawable.ic_brush, "试写与换笔",
                "在首页试写，再切换强度对比同一笔。试写内容不会出现在其他应用里。画板上点画笔可以换笔刷、调粗细。"),
            Triple(R.drawable.ic_dock, "移动工具栏",
                "开启画板后轻点小铅笔。按住任一按钮直接拖动，轻点九点手柄切换横排和竖排。"),
            Triple(R.drawable.ic_layers, "操作下方页面",
                "点「标注」切到「穿透」，可以翻页或滚动，笔迹留在原处。再点「穿透」继续写。"),
            Triple(R.drawable.ic_close, "收起与清空",
                "轻点「×」收起并保留笔迹，长按后松开可清空并收起。关闭悬浮画板会结束本次标注。")
        )
        guides.forEach { (glyph, heading, detail) ->
            val row = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(icon(glyph, SAGE), LinearLayout.LayoutParams(dp(19), dp(19)).apply {
                    marginEnd = dp(9)
                })
                addView(label(heading, 16, INK, true))
            }
            content.addView(row, spaced(18))
            content.addView(label(detail, 14, 0xFF5D5A53.toInt()).apply {
                setLineSpacing(dp(3).toFloat(), 1f)
            }, spaced(6))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("使用说明")
            .setView(ScrollView(this).apply { addView(content) })
            .setPositiveButton("知道了", null)
            .show()
        dialog.window?.setBackgroundDrawable(rounded(PAPER, 24))
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(SAGE)
    }

    private fun controlCard() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(Color.WHITE, 28, HAIRLINE)
        elevation = dp(1).toFloat()
        setPadding(dp(20), dp(17), dp(18), dp(10))

        val switchRow = LinearLayout(this@MainActivity).apply {
            gravity = Gravity.CENTER_VERTICAL
        }
        val copy = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            controlTitle = label("", 18, INK, true)
            controlSubtitle = label("", 13, 0xFF68645F.toInt())
            addView(controlTitle)
            addView(controlSubtitle, spaced(4))
        }
        switchRow.addView(copy, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(9) })
        toggle = PaperSwitch(this@MainActivity).apply {
            contentDescription = "开启或关闭悬浮球"
            setOnCheckedChangeListener { _, checked ->
                if (!updating) {
                    if (checked) requestStart()
                    else stopService(Intent(this@MainActivity, OverlayService::class.java))
                    refresh()
                }
            }
        }
        switchRow.addView(toggle, LinearLayout.LayoutParams(dp(52), dp(50)))
        switchRow.setOnClickListener { if (toggle.isEnabled) toggle.performClick() }
        addView(switchRow, spaced(0))

        addView(View(this@MainActivity).apply { setBackgroundColor(HAIRLINE) },
            LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(12) }
        )

        val permissions = LinearLayout(this@MainActivity).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
        }
        permissionDot = dot(8, LIGHT_STONE)
        permissions.addView(permissionDot, LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(9) })
        permissionStatus = label("", 13, 0xFF68645F.toInt())
        permissions.addView(permissionStatus, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })

        permissionEntry = LinearLayout(this@MainActivity).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            setPadding(dp(10), 0, dp(10), 0)
            permissionEntryLabel = label("", 13, INK, true)
            addView(permissionEntryLabel)
            permissionChevron = icon(R.drawable.ic_chevron, STONE)
            addView(permissionChevron, LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginStart = dp(4) })
            overlayClick(::openOverlaySettings)
        }
        permissions.addView(permissionEntry, LinearLayout.LayoutParams(-2, -2))
        addView(permissions, spaced(3))
    }

    private fun dot(size: Int, color: Int) = View(this).apply {
        background = rounded(color, size)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private class PaperSwitch(context: Context) : CompoundButton(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val density = resources.displayMetrics.density

        init {
            buttonDrawable = null
            background = context.ripple(Color.TRANSPARENT, 24, HAIRLINE)
            isFocusable = true
            isClickable = true
        }

        override fun getAccessibilityClassName(): CharSequence = "android.widget.Switch"

        override fun setChecked(checked: Boolean) {
            super.setChecked(checked)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val left = width / 2f - 22f * density
            val right = width / 2f + 22f * density
            val centerY = height / 2f
            val radius = 12f * density
            paint.color = if (isChecked) INK else 0xFFDDD8CE.toInt()
            canvas.drawRoundRect(left, centerY - radius, right, centerY + radius, radius, radius, paint)
            paint.color = WARM_WHITE
            val knobX = if (isChecked) right - radius else left + radius
            canvas.drawCircle(knobX, centerY, 9f * density, paint)
        }
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(
            this, receiver, IntentFilter(OverlayService.STATE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED
        )
        startingOverlay = false
        refresh()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        refresh()
        offerNotificationPermission()
    }

    override fun onPause() {
        resumed = false
        super.onPause()
    }

    override fun onStop() {
        unregisterReceiver(receiver)
        super.onStop()
    }

    private fun refresh() {
        val allowed = Settings.canDrawOverlays(this)
        val enabled = OverlayService.running
        controlTitle.text = if (enabled) "悬浮画板已开启" else "悬浮画板"
        controlSubtitle.text = when {
            startingOverlay -> "正在开启悬浮球…"
            enabled -> "轻点小铅笔，开始标注"
            else -> startError ?: "在其他应用上书写、圈画"
        }
        permissionDot.background = rounded(if (allowed) SAGE else LIGHT_STONE, 8)
        permissionStatus.text = if (allowed) "悬浮窗权限已开启" else "悬浮窗权限未开启"
        permissionEntryLabel.text = if (allowed) "管理" else "开启权限"
        permissionEntryLabel.setTextColor(if (allowed) INK else WARM_WHITE)
        permissionEntry.background = if (allowed) ripple(Color.TRANSPARENT, 19, HAIRLINE)
            else ripple(INK, 19, 0x24FFFFFF)
        permissionChevron.visibility = if (allowed) View.VISIBLE else View.GONE
        updating = true
        toggle.isChecked = enabled || startingOverlay
        toggle.isEnabled = !startingOverlay
        updating = false
    }

    private fun requestStart() {
        startError = null
        if (!Settings.canDrawOverlays(this)) {
            AlertDialog.Builder(this)
                .setMessage("开启悬浮球前，请先允许本应用显示在其他应用上层。")
                .setPositiveButton("去授权") { _, _ -> openOverlaySettings() }
                .setNegativeButton("取消", null)
                .show()
            return
        }
        try {
            startForegroundService(Intent(this, OverlayService::class.java))
            startingOverlay = true
        } catch (_: IllegalStateException) {
            startError = "请在应用可见时开启悬浮球"
        } catch (_: SecurityException) {
            startError = "系统当前不允许开启悬浮球"
        }
    }

    private fun offerNotificationPermission() {
        if (!resumed || !OverlayService.running || Build.VERSION.SDK_INT < 33) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val preferences = getPreferences(MODE_PRIVATE)
        if (preferences.getBoolean("notificationPrompted", false)) return
        preferences.edit().putBoolean("notificationPrompted", true).apply()
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), NOTIFICATION_REQUEST)
    }

    private fun openOverlaySettings() {
        val action = Settings.ACTION_MANAGE_OVERLAY_PERMISSION
        try {
            startActivity(Intent(action, Uri.parse("package:$packageName")))
        } catch (_: android.content.ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun spaced(top: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }

    companion object {
        private const val NOTIFICATION_REQUEST = 1
    }
}
