package app.saywrite.keyboard

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

enum class Action { CHAR, BACKSPACE, ENTER, SHIFT, SPACE, SYMBOLS, LANG, VOICE }
enum class KeyStyle { NORMAL, FUNC, ACCENT }

class Key(
    val label: String,
    val action: Action = Action.CHAR,
    val weight: Float = 1f,
    val style: KeyStyle = if (action == Action.CHAR || action == Action.SPACE) KeyStyle.NORMAL else KeyStyle.FUNC,
    val value: String = label,
)

/** 鍵盤排列：注音（大千式）、英文、符號。 */
object Layouts {
    private fun chars(s: String) = s.map { Key(it.toString()) }

    private fun bottom(modeKey: Key, punct: String, symLabel: String = "?123") = listOf(
        Key(symLabel, Action.SYMBOLS, 1.4f),
        modeKey,
        Key("🎤", Action.VOICE, 1.4f, KeyStyle.ACCENT),
        Key("", Action.SPACE, 4f),
        Key(punct, weight = 1f),
        Key("⏎", Action.ENTER, 1.6f),
    )

    val zhuyin = listOf(
        chars("ㄅㄉˇˋㄓˊ˙ㄚㄞㄢㄦ"),
        chars("ㄆㄊㄍㄐㄔㄗㄧㄛㄟㄣ，"),
        chars("ㄇㄋㄎㄑㄕㄘㄨㄜㄠㄤ。"),
        chars("ㄈㄌㄏㄒㄖㄙㄩㄝㄡㄥ") + Key("⌫", Action.BACKSPACE),
        bottom(Key("英", Action.LANG, 1f), "？"),
    )

    val english = listOf(
        chars("qwertyuiop"),
        listOf(Key("", weight = 0.5f, value = "")) + chars("asdfghjkl") + Key("", weight = 0.5f, value = ""),
        listOf(Key("⇧", Action.SHIFT, 1.5f)) + chars("zxcvbnm") + Key("⌫", Action.BACKSPACE, 1.5f),
        bottom(Key("注", Action.LANG, 1f), "."),
    )

    val symbols = listOf(
        chars("1234567890"),
        chars("，。？！、：；「」…"),
        chars("@#$%&*()-+"),
        chars("~/=_\"'『』—") + Key("⌫", Action.BACKSPACE),
        bottom(Key("中/英", Action.LANG, 1f), ",", symLabel = "返回"),
    )
}

class KeyboardView(context: Context) : View(context) {
    interface Listener { fun onKey(key: Key) }

    var listener: Listener? = null
    var rows: List<List<Key>> = Layouts.zhuyin
        set(v) { field = v; requestLayout(); invalidate() }
    var shifted = false
        set(v) { field = v; invalidate() }
    var spaceLabel = ""
        set(v) { field = v; invalidate() }
    var enterLabel = "⏎"
        set(v) { field = v; invalidate() }

    private val dp = resources.displayMetrics.density
    private val rowHeight = 54 * dp
    private val gap = 3 * dp
    private val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private val bgColor = if (dark) 0xFF1B1B1F.toInt() else 0xFFE4E5EA.toInt()
    private val keyColor = if (dark) 0xFF3A3A40.toInt() else 0xFFFFFFFF.toInt()
    private val funcColor = if (dark) 0xFF2A2A2F.toInt() else 0xFFC9CBD3.toInt()
    private val accentColor = 0xFF5B45FF.toInt()
    private val pressColor = if (dark) 0xFF55555E.toInt() else 0xFFB8BAC4.toInt()
    private val textColor = if (dark) 0xFFF2F2F5.toInt() else 0xFF1C1C1E.toInt()

    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (dark) 0xFF0E0E10.toInt() else 0xFFA9ABB3.toInt() }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; color = textColor }

    private class Placed(val key: Key, val rect: RectF)
    private var placed = emptyList<Placed>()
    private var pressed: Placed? = null
    private val handler = Handler(Looper.getMainLooper())
    private val repeat = object : Runnable {
        override fun run() {
            val p = pressed ?: return
            listener?.onKey(p.key)
            handler.postDelayed(this, 50)
        }
    }

    init { setBackgroundColor(bgColor) }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = (rows.size * rowHeight + gap * 2).toInt()
        setMeasuredDimension(w, h)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = place()

    override fun requestLayout() { super.requestLayout(); if (width > 0) place() }

    private fun place() {
        val out = ArrayList<Placed>()
        val w = width.toFloat()
        // 每一列用「最多鍵的那一列」當基準寬度，短的列置中，跟一般手機鍵盤一樣
        val unit = w / rows.maxOf { r -> r.sumOf { it.weight.toDouble() } }.toFloat()
        rows.forEachIndexed { i, row ->
            val total = row.sumOf { it.weight.toDouble() }.toFloat() * unit
            var x = (w - total) / 2
            val top = gap + i * rowHeight
            for (k in row) {
                val kw = k.weight * unit
                if (k.value.isNotEmpty() || k.action != Action.CHAR) {
                    out.add(Placed(k, RectF(x + gap, top + gap, x + kw - gap, top + rowHeight - gap)))
                }
                x += kw
            }
        }
        placed = out
    }

    override fun onDraw(canvas: Canvas) {
        val r = 7 * dp
        for (p in placed) {
            val k = p.key
            keyPaint.color = when {
                p === pressed -> pressColor
                k.style == KeyStyle.ACCENT -> accentColor
                k.style == KeyStyle.FUNC -> funcColor
                k.action == Action.SHIFT && shifted -> accentColor
                else -> keyColor
            }
            canvas.drawRoundRect(p.rect.left, p.rect.top + 1.5f * dp, p.rect.right, p.rect.bottom + 1.5f * dp, r, r, shadowPaint)
            canvas.drawRoundRect(p.rect, r, r, keyPaint)

            var label = when (k.action) {
                Action.SPACE -> spaceLabel
                Action.ENTER -> enterLabel
                else -> k.label
            }
            if (shifted && k.action == Action.CHAR && label.length == 1) label = label.uppercase()
            textPaint.color = if (k.style == KeyStyle.ACCENT && p !== pressed) 0xFFFFFFFF.toInt() else textColor
            textPaint.textSize = when {
                k.action == Action.SPACE -> 14 * dp
                label.length > 2 -> 14 * dp
                k.style == KeyStyle.FUNC -> 17 * dp
                else -> 21 * dp
            }
            val y = p.rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2
            canvas.drawText(label, p.rect.centerX(), y, textPaint)
        }
    }

    private fun keyAt(x: Float, y: Float): Placed? {
        placed.firstOrNull { it.rect.contains(x, y) }?.let { return it }
        // 落在縫隙時，找最近的鍵
        return placed.minByOrNull {
            val dx = it.rect.centerX() - x; val dy = it.rect.centerY() - y; dx * dx + dy * dy
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                // 第二根手指按下時，先送出第一根手指的鍵（快速打字）
                pressed?.let { if (e.actionMasked == MotionEvent.ACTION_POINTER_DOWN) release(it) }
                val i = e.actionIndex
                val p = keyAt(e.getX(i), e.getY(i)) ?: return true
                pressed = p
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                if (p.key.action == Action.BACKSPACE) {
                    listener?.onKey(p.key)
                    handler.postDelayed(repeat, 400)
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val p = pressed ?: return true
                if (p.key.action != Action.BACKSPACE) {
                    val i = e.findPointerIndex(e.getPointerId(e.actionIndex))
                    val np = keyAt(e.getX(i), e.getY(i))
                    if (np != null && np !== p) { pressed = np; invalidate() }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> pressed?.let { release(it) }
            MotionEvent.ACTION_CANCEL -> { handler.removeCallbacks(repeat); pressed = null; invalidate() }
        }
        return true
    }

    private fun release(p: Placed) {
        handler.removeCallbacks(repeat)
        pressed = null
        if (p.key.action != Action.BACKSPACE) listener?.onKey(p.key)
        invalidate()
    }
}
