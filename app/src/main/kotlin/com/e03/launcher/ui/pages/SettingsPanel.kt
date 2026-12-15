package com.e03.launcher.ui.pages

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.e03.launcher.core.PlatformInfo
import com.e03.launcher.core.PlatformRules
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.Skin
import com.e03.launcher.core.media.MediaBridge
import com.e03.launcher.ui.Ui
import java.util.Locale
import kotlin.math.abs

/** 设置面板浮层：外观（日间/夜间）、平台覆盖（自动/E03/820A）、系统信息。 */
class SettingsPanel(
    context: Context,
    private val prefs: Prefs,
    initialProfile: PlatformInfo,
    private val versionName: String,
    private val versionCode: Long,
    private val sourceLines: List<String> = emptyList(),
    private val onNightChange: (Boolean) -> Unit,
    private val onOverrideChange: (Int) -> Unit,
    private val onClose: () -> Unit,
) : View(context) {
    var profile: PlatformInfo = initialProfile
        set(value) {
            field = value
            invalidate()
        }

    private val panel = Ui.rect(360f, 88f, 1560f, 948f)
    private val closeRect = Ui.rect(1400f, 124f, 1512f, 180f)
    private val dayChip = Ui.rect(408f, 248f, 568f, 312f)
    private val nightChip = Ui.rect(584f, 248f, 744f, 312f)
    private val autoChip = Ui.rect(408f, 380f, 568f, 444f)
    private val e03Chip = Ui.rect(584f, 380f, 744f, 444f)
    private val e820aChip = Ui.rect(760f, 380f, 920f, 444f)
    private val mediaChip = Ui.rect(960f, 380f, 1180f, 444f)

    private var downX = 0f
    private var downY = 0f

    override fun onDraw(canvas: Canvas) {
        val p = Skin.pal
        canvas.drawColor(p.scrim)
        Ui.card(canvas, panel, 36f, strong = true)

        Ui.text(canvas, "设置", 408f, 152f, 46f, p.text, bold = true)
        Ui.pill(canvas, closeRect, p.surfaceSoft, p.stroke)
        Ui.text(canvas, "完成", closeRect.centerX(), closeRect.centerY(), 22f, p.text, bold = true, align = Ui.Align.CENTER)

        // 外观
        Ui.text(canvas, "外观", 408f, 224f, 22f, p.textDim)
        drawChip(canvas, dayChip, "日间", !prefs.nightMode)
        drawChip(canvas, nightChip, "夜间", prefs.nightMode)

        // 平台
        val override = prefs.platformOverride
        Ui.text(canvas, "平台", 408f, 356f, 22f, p.textDim)
        drawChip(canvas, autoChip, "自动", override == PlatformRules.OVERRIDE_AUTO)
        drawChip(canvas, e03Chip, "E03", override == PlatformRules.OVERRIDE_E03)
        drawChip(canvas, e820aChip, "820A", override == PlatformRules.OVERRIDE_E820A)
        drawChip(canvas, mediaChip, "媒体授权", false)
        Ui.text(canvas, if (MediaBridge.get().notificationAccessGranted(context)) "已授权" else "未授权", 1200f, 412f, 20f, p.textDim)
        val info = profile
        val mode = if (info.overridden) "手动指定" else "自动识别"
        Ui.text(canvas, "当前：${info.platform.label}（$mode） · 网关顺序 ${info.gatewayOrder}", 408f, 476f, 20f, p.textDim)

        Ui.line(canvas, 408f, 506f, 1512f, 506f, p.stroke, 1.5f)

        // 系统信息
        Ui.text(canvas, "系统信息", 408f, 534f, 22f, p.textDim)
        drawRow(canvas, 574f, "系统", "Android ${PlatformRules.androidName(info.sdkInt)}（API ${info.sdkInt}）", "ABI", info.abi.ifEmpty { "—" })
        drawRow(
            canvas, 618f,
            "屏幕", "${info.screenWidth}×${info.screenHeight} · ${info.densityDpi}dpi",
            "设计缩放", String.format(Locale.US, "%.3f", info.designScale),
        )
        drawRow(canvas, 662f, "平台", "${info.platform.label}（$mode）", "平台签名", if (info.platformSigned) "是" else "否")
        drawRow(canvas, 706f, "系统 UID", if (info.systemUid) "是（1000）" else "否", "默认桌面", if (info.defaultLauncher) "是" else "否")
        drawRow(canvas, 750f, "版本", "v$versionName（$versionCode）", "后台服务", "前台保活 + 开机自启")

        Ui.line(canvas, 408f, 792f, 1512f, 792f, p.stroke, 1.5f)

        // 说明
        Ui.text(canvas, "数据来源", 408f, 820f, 22f, p.textDim)
        sourceLines.take(4).forEachIndexed { index, line ->
            Ui.text(canvas, line, 408f, 854f + index * 26f, 19f, p.textDim)
        }
    }

    private fun drawChip(c: Canvas, rect: RectF, label: String, selected: Boolean) {
        val p = Skin.pal
        Ui.pill(c, rect, if (selected) p.accent else p.surfaceSoft, if (selected) null else p.stroke)
        Ui.text(c, label, rect.centerX(), rect.centerY(), 24f, if (selected) p.accentInk else p.text, bold = selected, align = Ui.Align.CENTER)
    }

    private fun drawRow(c: Canvas, y: Float, leftLabel: String, leftValue: String, rightLabel: String, rightValue: String) {
        val p = Skin.pal
        Ui.text(c, leftLabel, 408f, y, 20f, p.textDim)
        Ui.text(c, Ui.fitText(leftValue, 22f, 436f), 500f, y, 22f, p.text)
        Ui.text(c, rightLabel, 960f, y, 20f, p.textDim)
        Ui.text(c, Ui.fitText(rightValue, 22f, 452f), 1060f, y, 22f, p.text)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (abs(event.x - downX) < 28f && abs(event.y - downY) < 28f) {
                    handleTap(event.x, event.y)
                }
                return true
            }
        }
        return true
    }

    private fun handleTap(x: Float, y: Float) {
        if (!panel.contains(x, y) || closeRect.contains(x, y)) {
            onClose()
            return
        }
        when {
            dayChip.contains(x, y) -> if (prefs.nightMode) onNightChange(false)
            nightChip.contains(x, y) -> if (!prefs.nightMode) onNightChange(true)
            autoChip.contains(x, y) -> if (prefs.platformOverride != PlatformRules.OVERRIDE_AUTO) onOverrideChange(PlatformRules.OVERRIDE_AUTO)
            e03Chip.contains(x, y) -> if (prefs.platformOverride != PlatformRules.OVERRIDE_E03) onOverrideChange(PlatformRules.OVERRIDE_E03)
            e820aChip.contains(x, y) -> if (prefs.platformOverride != PlatformRules.OVERRIDE_E820A) onOverrideChange(PlatformRules.OVERRIDE_E820A)
            mediaChip.contains(x, y) -> MediaBridge.get().openNotificationAccess(context)
        }
    }
}
