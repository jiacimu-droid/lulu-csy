package com.lulucsy.annotation

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var permission: Button
    private lateinit var toggle: Switch
    private var updating = false
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(32), dp(24), dp(24))
            setBackgroundColor(0xFFF4F7FB.toInt())
        }
        val screen = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(0xFFF4F7FB.toInt())
            addView(body)
        }
        screen.setOnApplyWindowInsetsListener { view, insets ->
            @Suppress("DEPRECATION")
            view.setPadding(
                insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                insets.systemWindowInsetRight, insets.systemWindowInsetBottom
            )
            insets
        }
        setContentView(screen)

        body.addView(label("全局悬浮标注", 30, bold = true))
        body.addView(label("在题目、网页和其他应用上写字、画线与打钩。", 16), spaced(10))
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.WHITE, 18)
            setPadding(dp(18), dp(16), dp(18), dp(16))
        }
        body.addView(card, spaced(24))
        card.addView(label("悬浮窗权限", 19, bold = true))
        card.addView(label("在系统设置中允许本应用显示在其他应用上层。", 15), spaced(8))
        permission = Button(this).apply {
            text = "去授权"
            setOnClickListener { openOverlaySettings() }
        }
        card.addView(permission, spaced(10))

        toggle = Switch(this).apply {
            text = "开启悬浮球"
            textSize = 19f
            setTextColor(0xFF172B42.toInt())
            background = rounded(Color.WHITE, 18)
            setPadding(dp(18), dp(12), dp(18), dp(12))
            minHeight = dp(64)
            gravity = Gravity.CENTER_VERTICAL
            setOnCheckedChangeListener { _, checked ->
                if (!updating) {
                    if (checked) requestStart()
                    else stopService(Intent(this@MainActivity, OverlayService::class.java))
                    refresh()
                }
            }
        }
        body.addView(toggle, spaced(16))
        body.addView(label("如何使用", 19, bold = true), spaced(24))
        body.addView(label("拖动悬浮球可换位置，松手贴边。轻点打开画板，再点收起。", 15), spaced(8))
        body.addView(label("标注模式用于书写。穿透模式保留屏幕上的笔迹，可继续滑动、翻页和缩放。", 15), spaced(8))
        body.addView(label("收起时保留笔迹，长按工具栏「收起」可清空并收起。关闭服务后会结束本次标注。", 15), spaced(8))
    }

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
        permission.text = if (allowed) "已授权 · 管理权限" else "去授权"
        updating = true
        toggle.isChecked = OverlayService.running
        toggle.text = if (OverlayService.running) "悬浮球已开启" else "开启悬浮球"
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

    private fun label(value: String, size: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(0xFF172B42.toInt())
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun spaced(top: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }

    companion object {
        private const val NOTIFICATION_REQUEST = 1
    }
}
