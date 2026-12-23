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
import com.e03.launcher.core.ServiceLedger
import com.e03.launcher.core.ServiceRecord
import com.e03.launcher.core.Skin
import com.e03.launcher.ui.Ui
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 记录保养浮层：里程默认带入车机总里程；预设项多选（对照 LubeLogger/Fuelio 常见类目）+ 手填自定义；
 * 费用与备注可选。输入用真实 EditText（设计坐标定位）。
 */
class ServiceEntryPage(
    context: Context,
    private val state: DeskState,
    private val onSaved: (ServiceRecord) -> Unit,
    val close: () -> Unit,
) : FrameLayout(context) {

    private val panel = Ui.rect(360f, 56f, 1560f, 1000f)
    private val closeRect = Ui.rect(1410f, 88f, 1516f, 142f)
    private val cancelRect = Ui.rect(980f, 900f, 1140f, 968f)
    private val saveRect = Ui.rect(1160f, 900f, 1500f, 968f)
    private val today = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())
    private val selected = linkedSetOf<String>()
    private var showError = false
    private val sheet = SheetView()

    private val intFilter = InputFilter { source, start, end, dest, dstart, dend ->
        val candidate = dest.subSequence(0, dstart).toString() + source.subSequence(start, end) + dest.subSequence(dend, dest.length)
        if (candidate.isEmpty() || Regex("^\\d{0,7}$").matches(candidate)) null else ""
    }
    private val decimalFilter = InputFilter { source, start, end, dest, dstart, dend ->
        val candidate = dest.subSequence(0, dstart).toString() + source.subSequence(start, end) + dest.subSequence(dend, dest.length)
        if (candidate.isEmpty() || Regex("^\\d{0,6}(\\.\\d{0,2})?$").matches(candidate)) null else ""
    }

    private val odoEdit = field("自动带入车机里程", true, intFilter, state.vehicle.odoKm?.toString().orEmpty())
    private val costEdit = field("可选", true, decimalFilter, "")
    private val customEdit = field("手填项目，可与上方多选并用", false, null, "")
    private val noteEdit = field("可选", false, null, "")

    init {
        setBackgroundColor(Color.TRANSPARENT)
        addView(sheet, LayoutParams(1920, 1080))
        addChild(odoEdit, 920, 214, 520, 44)
        addChild(costEdit, 920, 294, 520, 44)
        addChild(customEdit, 920, 694, 520, 44)
        addChild(noteEdit, 920, 774, 520, 44)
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

    private fun collectItems(): List<String> {
        val out = ArrayList<String>(selected.size + 1)
        out.addAll(selected)
        customEdit.text.toString().trim().takeIf { it.isNotEmpty() }?.let { out.add(it) }
        return out
    }

    private fun save() {
        val items = collectItems()
        if (items.isEmpty()) {
            showError = true
            sheet.invalidate()
            return
        }
        hideKeyboard()
        val now = System.currentTimeMillis()
        onSaved(
            ServiceRecord(
                id = now,
                at = now,
                odometerKm = odoEdit.text.toString().toIntOrNull()?.takeIf { it > 0 },
                items = items,
                costYuan = costEdit.text.toString().toDoubleOrNull()?.takeIf { it > 0 } ?: 0.0,
                note = noteEdit.text.toString().trim(),
            ),
        )
    }

    private fun chipRects(): List<Pair<String, RectF>> {
        val presets = ServiceLedger.PRESETS
        val left = 420f
        val top = 380f
        val gapX = 12f
        val gapY = 12f
        val cols = 5
        val cellW = 210f
        val cellH = 52f
        return presets.mapIndexed { i, label ->
            val col = i % cols
            val row = i / cols
            val l = left + col * (cellW + gapX)
            val t = top + row * (cellH + gapY)
            label to Ui.rect(l, t, l + cellW, t + cellH)
        }
    }

    private inner class SheetView : View(context) {
        private val hits = mutableListOf<Pair<RectF, () -> Unit>>()
        private var down: Pair<RectF, () -> Unit>? = null

        override fun onDraw(canvas: Canvas) {
            val p = Skin.pal
            hits.clear()
            canvas.drawColor(p.scrim)
            Ui.card(canvas, panel, 40f, strong = true)
            Ui.text(canvas, "记录保养", 420f, 116f, 38f, p.text, bold = true)
            val hint = if (state.vehicle.odoKm != null) "里程已带入车机读数 · 只存本地" else "暂无车机里程 · 可手填 · 只存本地"
            Ui.text(canvas, hint, 420f, 158f, 17f, p.textDim)
            Ui.text(canvas, "日期  $today", 1400f, 158f, 20f, p.textDim, align = Ui.Align.RIGHT)
            Ui.fillRound(canvas, closeRect, 22f, p.surfaceSoft)
            Ui.text(canvas, "关闭", closeRect.centerX(), closeRect.centerY(), 20f, p.text, bold = true, align = Ui.Align.CENTER)
            hits.add(closeRect to close)

            val odoBg = Ui.rect(900f, 204f, 1500f, 268f)
            Ui.fillRound(canvas, odoBg, 18f, p.surfaceSoft)
            Ui.text(canvas, "总里程 km", 420f, 236f, 24f, p.text)
            hits.add(odoBg to { focusEdit(odoEdit) })

            val costBg = Ui.rect(900f, 284f, 1500f, 348f)
            Ui.fillRound(canvas, costBg, 18f, p.surfaceSoft)
            Ui.text(canvas, "费用 元（可选）", 420f, 316f, 24f, p.text)
            hits.add(costBg to { focusEdit(costEdit) })

            Ui.text(canvas, "保养项目（可多选）", 420f, 360f, 18f, p.textDim, bold = true)
            for ((label, r) in chipRects()) {
                val on = label in selected
                Ui.fillRound(canvas, r, 18f, if (on) p.accent else p.surfaceSoft)
                Ui.text(
                    canvas, Ui.fitText(label, 18f, r.width() - 16f),
                    r.centerX(), r.centerY(), 18f,
                    if (on) p.accentInk else p.text, bold = on, align = Ui.Align.CENTER,
                )
                hits.add(r to {
                    if (on) selected.remove(label) else selected.add(label)
                    showError = false
                    invalidate()
                })
            }

            val customBg = Ui.rect(900f, 684f, 1500f, 748f)
            Ui.fillRound(canvas, customBg, 18f, p.surfaceSoft)
            Ui.text(canvas, "自定义项目", 420f, 716f, 24f, p.text)
            hits.add(customBg to { focusEdit(customEdit) })

            val noteBg = Ui.rect(900f, 764f, 1500f, 828f)
            Ui.fillRound(canvas, noteBg, 18f, p.surfaceSoft)
            Ui.text(canvas, "备注（可选）", 420f, 796f, 24f, p.text)
            hits.add(noteBg to { focusEdit(noteEdit) })

            Ui.text(canvas, "至少选一项预设或填写自定义项目。", 420f, 856f, 17f, p.textDim)
            if (showError) Ui.text(canvas, "请选择保养项目或填写自定义内容", 420f, 888f, 18f, p.danger, bold = true)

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
