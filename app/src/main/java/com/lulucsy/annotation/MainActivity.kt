package com.lulucsy.annotation

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

class MainActivity : Activity() {
    private lateinit var grantPermission: View
    private lateinit var permissionStatus: View
    private lateinit var toggleStatus: TextView
    private lateinit var toggle: Switch
    private var updating = false
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh()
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

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(26), dp(22), dp(24))
        }
        val centered = FrameLayout(this).apply {
            addView(body, FrameLayout.LayoutParams(-1, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        }
        val screen = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(0xFFF3F6FB.toInt())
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
            val width = minOf(dp(580), right - left - view.paddingLeft - view.paddingRight).coerceAtLeast(1)
            if (body.layoutParams.width != width) {
                body.layoutParams = (body.layoutParams as FrameLayout.LayoutParams).apply {
                    this.width = width
                }
            }
        }
        setContentView(screen)

        body.addView(header())
        body.addView(permissionCard(), spaced(24))
        body.addView(switchCard(), spaced(12))
        body.addView(title("如何使用", 17).apply {
            ViewCompat.setAccessibilityHeading(this, true)
        }, spaced(26))
        body.addView(guideCard(), spaced(10))
    }

    private fun header() = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        val mark = roundIcon(R.drawable.ic_brush, Color.WHITE, 0xFF3459D8.toInt(), 58, 28).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF5596FF.toInt(), 0xFF5855DE.toInt())
            ).apply { shape = GradientDrawable.OVAL }
        }
        addView(mark, LinearLayout.LayoutParams(dp(58), dp(58)))
        val copy = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            addView(title("全局悬浮标注", 25))
            addView(label("在题目和网页上直接圈画", 13, MUTED), spaced(3))
        }
        addView(copy, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(14) })
    }

    private fun permissionCard() = card().apply {
        addView(title("悬浮窗权限", 17))
        addView(label("允许画板显示在其他应用上层。", 14, MUTED), spaced(5))

        grantPermission = label("立即开启权限", 14, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(44)
            setPadding(dp(18), dp(8), dp(18), dp(8))
            background = ripple(0xFF2563EB.toInt(), 22, 0x33FFFFFF)
            overlayClick(::openOverlaySettings)
        }
        addView(grantPermission, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(14) })

        permissionStatus = LinearLayout(this@MainActivity).apply {
            gravity = Gravity.CENTER_VERTICAL
            val badge = LinearLayout(this@MainActivity).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(6), dp(10), dp(6))
                background = rounded(0xFFECFDF5.toInt(), 14)
                addView(icon(R.drawable.ic_check, 0xFF059669.toInt()), LinearLayout.LayoutParams(dp(16), dp(16)))
                addView(label("已授权", 13, 0xFF059669.toInt(), true), LinearLayout.LayoutParams(-2, -2).apply {
                    marginStart = dp(5)
                })
            }
            addView(badge)
            addView(View(this@MainActivity), LinearLayout.LayoutParams(0, 1, 1f))
            val manage = LinearLayout(this@MainActivity).apply {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(44)
                setPadding(dp(8), 0, dp(3), 0)
                contentDescription = "去管理悬浮窗权限"
                addView(label("去管理", 14, 0xFF245AC5.toInt(), true))
                addView(icon(R.drawable.ic_chevron, 0xFF245AC5.toInt()), LinearLayout.LayoutParams(dp(15), dp(15)))
                background = ripple(Color.TRANSPARENT, 12, 0x1F3B82F6)
                overlayClick(::openOverlaySettings)
            }
            addView(manage)
        }
        addView(permissionStatus, spaced(7))
    }

    private fun switchCard() = card().apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val mark = roundIcon(R.drawable.ic_brush, 0xFF2563EB.toInt(), 0xFFEAF2FF.toInt(), 42, 20)
        addView(mark, LinearLayout.LayoutParams(dp(42), dp(42)))
        val copy = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            addView(title("悬浮球", 16))
            toggleStatus = label("", 13, MUTED)
            addView(toggleStatus, spaced(3))
        }
        addView(copy, LinearLayout.LayoutParams(0, -2, 1f).apply {
            marginStart = dp(12)
            marginEnd = dp(8)
        })

        toggle = Switch(this@MainActivity).apply {
            contentDescription = "悬浮球开关"
            minimumHeight = dp(48)
            thumbTintList = switchColors(0xFF059669.toInt(), 0xFFF7FAFF.toInt())
            trackTintList = switchColors(0xFF91DFCA.toInt(), 0xFFA6B6CC.toInt())
            setOnCheckedChangeListener { _, checked ->
                if (!updating) {
                    if (checked) requestStart()
                    else stopService(Intent(this@MainActivity, OverlayService::class.java))
                    refresh()
                }
            }
        }
        addView(toggle, LinearLayout.LayoutParams(-2, -2))
    }

    private fun guideCard() = card().apply {
        guide(this, 1, "打开画板", "轻点悬浮球展开工具栏。拖动球可换边，松手自动贴边。")
        divider(this)
        guide(this, 2, "标注或穿透", "选笔刷或颜色开始圈画。切到穿透后，可以继续滑动、翻页或缩放。")
        divider(this)
        guide(this, 3, "收起画板", "点 × 保留笔迹，长按 × 清屏后收起。退出悬浮服务会结束本次标注。")
    }

    private fun guide(parent: LinearLayout, step: Int, name: String, detail: String) {
        val line = LinearLayout(this).apply { gravity = Gravity.TOP }
        val number = label(step.toString(), 13, 0xFF245AC5.toInt(), true).apply {
            gravity = Gravity.CENTER
            background = rounded(0xFFEAF2FF.toInt(), 14)
        }
        line.addView(number, LinearLayout.LayoutParams(dp(28), dp(28)))
        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(title(name, 14))
            addView(label(detail, 13, MUTED).apply { setLineSpacing(dp(3).toFloat(), 1f) }, spaced(3))
        }
        line.addView(copy, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(11) })
        parent.addView(line, spaced(0))
    }

    private fun divider(parent: LinearLayout) {
        parent.addView(View(this).apply { setBackgroundColor(0xFFE9EEF5.toInt()) },
            LinearLayout.LayoutParams(-1, dp(1)).apply {
                topMargin = dp(11)
                bottomMargin = dp(11)
                marginStart = dp(39)
            }
        )
    }

    private fun title(value: String, size: Int) = label(value, size, 0xFF18263C.toInt(), true)

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(Color.WHITE, 20, 0xFFE5EBF4.toInt())
        setPadding(dp(16), dp(15), dp(16), dp(15))
    }

    private fun roundIcon(resource: Int, tint: Int, fill: Int, diameter: Int, size: Int) = FrameLayout(this).apply {
        background = rounded(fill, diameter / 2)
        addView(icon(resource, tint), FrameLayout.LayoutParams(dp(size), dp(size), Gravity.CENTER))
    }

    private fun switchColors(checked: Int, unchecked: Int) = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(checked, unchecked)
    )

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(OverlayService.STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
        else @Suppress("UnspecifiedRegisterReceiverFlag") registerReceiver(receiver, filter)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onStop() {
        unregisterReceiver(receiver)
        super.onStop()
    }

    private fun refresh() {
        val allowed = Settings.canDrawOverlays(this)
        grantPermission.visibility = if (allowed) View.GONE else View.VISIBLE
        permissionStatus.visibility = if (allowed) View.VISIBLE else View.GONE
        updating = true
        toggle.isChecked = OverlayService.running
        toggleStatus.text = if (OverlayService.running) "已开启" else "已关闭"
        updating = false
    }

    private fun requestStart() {
        if (!Settings.canDrawOverlays(this)) {
            AlertDialog.Builder(this)
                .setMessage("开启悬浮球前，请先允许本应用显示在其他应用上层。")
                .setPositiveButton("去授权") { _, _ -> openOverlaySettings() }
                .setNegativeButton("取消", null)
                .show()
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !getPreferences(MODE_PRIVATE).getBoolean("notificationPrompted", false)
        ) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("notificationPrompted", true).apply()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), NOTIFICATION_REQUEST)
        } else startOverlay()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == NOTIFICATION_REQUEST && Settings.canDrawOverlays(this)) startOverlay()
    }

    private fun startOverlay() {
        try {
            startForegroundService(Intent(this, OverlayService::class.java))
        } catch (_: IllegalStateException) {
            Toast.makeText(this, "请在应用可见时开启悬浮球", Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(this, "系统当前不允许开启悬浮球", Toast.LENGTH_SHORT).show()
        }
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
        private val MUTED = 0xFF4B5C75.toInt()
    }
}
