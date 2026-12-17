package com.e03.launcher.ui.pages

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import com.e03.launcher.core.DeskState
import com.e03.launcher.core.FuelRecord
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.Skin
import com.e03.launcher.ui.Ui
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 记录加油浮层（v0.26.0，对照参考 App 的 FuelEntryDialog）：
 * 日期（今天，只读）+ 总里程 km（可空）+ 加油量 L + 单价 元/L + 标号 92/95/98 + 备注（可选）；
 * 总价按「加油量 × 单价」实时计算，保存后回调 [onSaved]。输入用真实 EditText（设计坐标 px 定位，随内容整体缩放）。
 */
class FuelEntryPage(
    context: Context,
    private val prefs: Prefs,
    private val state: DeskState,
    private val estimateLiters: String?,
    lastFuel: FuelRecord?,
    private val onSaved: (FuelRecord) -> Unit,
    val close: () -> Unit,
) : FrameLayout(context) {

    private val panel = Ui.rect(480f, 110f, 1440f, 970f)
    private val closeRect = Ui.rect(1290f, 146f, 1396f, 200f)
    private val cancelRect = Ui.rect(860f, 836f, 1020f, 904f)
    private val saveRect = Ui.rect(1040f, 836f, 1380f, 904f)
    private val rowTops = listOf(332f, 412f, 492f)
    private val noteTop = 660f
    private val gradeRects = listOf(
        Ui.rect(900f, 580f, 1010f, 634f),
        Ui.rect(1022f, 580f, 1132f, 634f),
        Ui.rect(1144f, 580f, 1254f, 634f),
    )
    private val grades = listOf("92", "95", "98")
    private val today = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())
    private var grade = lastFuel?.grade?.takeIf { it in grades } ?: "95"
    private var showError = false
    private val sheet = SheetView()

    private val decimalFilter = InputFilter { source, start, end, dest, dstart, dend ->
        val candidate = dest.subSequence(0, dstart).toString() + source.subSequence(start, end) + dest.subSequence(dend, dest.length)
        if (candidate.isEmpty() || Regex("^\\d{0,3}(\\.\\d{0,2})?$").matches(candidate)) null else ""
    }
    private val intFilter = InputFilter { source, start, end, dest, dstart, dend ->
        val candidate = dest.subSequence(0, dstart).toString() + source.subSequence(start, end) + dest.subSequence(dend, dest.length)
        if (candidate.isEmpty() || Regex("^\\d{0,7}$").matches(candidate)) null else ""
    }

    private val odoEdit = field("输入当前总里程", true, intFilter, state.vehicle.odoKm?.toString().orEmpty())
    private val litersEdit = field("例如 45.5", true, decimalFilter, estimateLiters.orEmpty())
    private val priceEdit = field("例如 7.88", true, decimalFilter, prefs.fuelPrice.ifBlank { lastFuel?.price?.toString().orEmpty() })
    private val noteEdit = field("可选", false, null, "")
    private val edits = listOf(odoEdit, litersEdit, priceEdit)

    init {
        setBackgroundColor(Color.TRANSPARENT)
        addView(sheet, LayoutParams(1920, 1080))
        addChild(odoEdit, 920, rowTops[0].toInt() + 10, 440, 44)
        addChild(litersEdit, 920, rowTops[1].toInt() + 10, 440, 44)
        addChild(priceEdit, 920, rowTops[2].toInt() + 10, 440, 44)
        addChild(noteEdit, 920, noteTop.toInt() + 12, 440, 44)
    }

    private fun addChild(v: View, x: Int, y: Int, w: Int, h: Int) {
        val lp = LayoutParams(w, h)
        lp.leftMargin = x
        lp.topMargin = y
        lp.gravity = Gravity.TOP or Gravity.START
        addView(v, lp)
    }

    private fun field(hintText: String, numeric: Boolean, filter: InputFilter?, initial: String): EditText = EditText(context).apply {
        setBackgroundResource(0)
        setTextSize(TypedValue.COMPLEX_UNIT_PX, 26f)
        setTextColor(Skin.pal.text)
        setHintTextColor(Ui.withAlpha(Skin.pal.textDim, 0x99))
        hint = hintText
        isSingleLine = true
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, 0, 0, 0)
        inputType = if (numeric) {
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        } else {
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        imeOptions = EditorInfo.IME_ACTION_DONE
        if (filter != null) filters = arrayOf(filter)
        if (initial.isNotEmpty()) setText(initial)
        setOnEditorActionListener { _, _, _ ->
            hideKeyboard()
            true
        }
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (showError) showError = false
                sheet.invalidate()
            }
        })
    }

    private fun totalYuan(): Double {
        val liters = litersEdit.text.toString().toDoubleOrNull() ?: 0.0
        val price = priceEdit.text.toString().toDoubleOrNull() ?: 0.0
        return if (liters > 0.0 && price > 0.0) liters * price else 0.0
    }

    private fun focusEdit(edit: EditText) {
        edit.requestFocus()
        edit.setSelection(edit.text.length)
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        imm.hideSoftInputFromWindow(windowToken, 0)
    }

    private fun save() {
        val liters = litersEdit.text.toString().toDoubleOrNull() ?: 0.0
        val price = priceEdit.text.toString().toDoubleOrNull() ?: 0.0
        if (liters <= 0.0 || price <= 0.0) {
            showError = true
            sheet.invalidate()
            return
        }
        hideKeyboard()
        val now = System.currentTimeMillis()
        val record = FuelRecord(
            id = now,
            at = now,
            odometerKm = odoEdit.text.toString().toIntOrNull()?.takeIf { it > 0 },
            liters = liters,
            price = price,
            totalYuan = liters * price,
            grade = grade,
            note = noteEdit.text.toString().trim(),
        )
        prefs.saveFuel(null, priceEdit.text.toString())
        onSaved(record)
    }

    private inner class SheetView : View(context) {
        private val hits = mutableListOf<Pair<RectF, () -> Unit>>()
        private var down: Pair<RectF, () -> Unit>? = null

        override fun onDraw(canvas: Canvas) {
            val p = Skin.pal
            hits.clear()
            canvas.drawColor(p.scrim)
            Ui.card(canvas, panel, 40f, strong = true)
            Ui.text(canvas, "记录加油", 540f, 178f, 38f, p.text, bold = true)
            Ui.text(canvas, if (estimateLiters == null) "总价自动计算 · 只存本地" else "已带入估算升数 · 保存前请核对实际加油量", 540f, 224f, 17f, p.textDim)
            Ui.text(canvas, "日期  $today", 1380f, 224f, 20f, p.textDim, align = Ui.Align.RIGHT)
            Ui.fillRound(canvas, closeRect, 22f, p.surfaceSoft)
            Ui.text(canvas, "关闭", closeRect.centerX(), closeRect.centerY(), 20f, p.text, bold = true, align = Ui.Align.CENTER)
            hits.add(closeRect to close)

            val labels = listOf("总里程 km", "加油量 L", "单价 元/L")
            for (i in 0..2) {
                val bg = Ui.rect(900f, rowTops[i], 1380f, rowTops[i] + 64f)
                Ui.fillRound(canvas, bg, 18f, p.surfaceSoft)
                Ui.text(canvas, labels[i], 540f, rowTops[i] + 32f, 24f, p.text)
                hits.add(bg to { focusEdit(edits[i]) })
            }

            Ui.text(canvas, "标号", 540f, 606f, 24f, p.text)
            grades.forEachIndexed { i, g ->
                val r = gradeRects[i]
                val selected = grade == g
                Ui.fillRound(canvas, r, 18f, if (selected) p.accent else p.surfaceSoft)
                Ui.text(canvas, "$g#", r.centerX(), r.centerY(), 22f, if (selected) p.accentInk else p.text, bold = true, align = Ui.Align.CENTER)
                hits.add(r to { grade = g; invalidate() })
            }

            val noteBg = Ui.rect(900f, noteTop, 1380f, noteTop + 64f)
            Ui.fillRound(canvas, noteBg, 18f, p.surfaceSoft)
            Ui.text(canvas, "备注（可选）", 540f, noteTop + 32f, 24f, p.text)
            hits.add(noteBg to { focusEdit(noteEdit) })

            Ui.text(canvas, "按「加油量 × 单价」计算；油价可手动改。", 540f, 760f, 17f, p.textDim)
            if (showError) Ui.text(canvas, "加油量和单价都要填大于 0 的数字", 540f, 796f, 18f, p.danger, bold = true)

            val total = totalYuan()
            Ui.text(canvas, "总价", 540f, 832f, 19f, p.textDim)
            Ui.text(canvas, if (total > 0.0) "¥%.2f".format(Locale.US, total) else "¥0", 540f, 872f, 42f, p.accent, bold = true)

            Ui.fillRound(canvas, cancelRect, 22f, p.surfaceSoft)
            Ui.text(canvas, "取消", cancelRect.centerX(), cancelRect.centerY(), 22f, p.text, bold = true, align = Ui.Align.CENTER)
            hits.add(cancelRect to close)
            Ui.fillRound(canvas, saveRect, 22f, p.accent)
            Ui.text(canvas, "确认并保存记录", saveRect.centerX(), saveRect.centerY(), 24f, p.accentInk, bold = true, align = Ui.Align.CENTER)
            hits.add(saveRect to { save() })
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> down = hits.firstOrNull { it.first.contains(event.x, event.y) }
                MotionEvent.ACTION_CANCEL -> down = null
                MotionEvent.ACTION_UP -> {
                    down?.takeIf { it.first.contains(event.x, event.y) }?.second?.invoke()
                    down = null
                    invalidate()
                }
            }
            return true
        }
    }
}
