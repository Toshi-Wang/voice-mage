package app.saywrite.keyboard

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

class SayWriteIME : InputMethodService(), KeyboardView.Listener {

    private enum class Mode { ZHUYIN, ENGLISH, SYMBOLS }

    private lateinit var prefs: Prefs
    private lateinit var keyboard: KeyboardView
    private lateinit var candRow: LinearLayout
    private lateinit var candScroll: HorizontalScrollView
    private lateinit var voicePanel: LinearLayout
    private lateinit var voiceStatus: TextView
    private lateinit var voiceSub: TextView
    private lateinit var voiceDot: View
    private lateinit var voiceDone: TextView
    private lateinit var voiceCancel: TextView

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var dict: ZhuyinDict? = null

    private var mode = Mode.ZHUYIN
    private var lang = Mode.ZHUYIN          // 上一次用的語言（從符號頁返回用）
    private var capsLock = false
    private var lastShiftTap = 0L

    // 注音組字狀態
    private val syls = ArrayList<String>()
    private val cur = ZhuyinSyllable()

    // 語音
    private lateinit var recorder: Recorder
    private var voiceBusy = false
    private var pulse: ObjectAnimator? = null
    private val ticker = object : Runnable {
        override fun run() {
            if (!recorder.isRecording) return
            val s = (System.currentTimeMillis() - recorder.startedAt) / 1000
            voiceSub.text = String.format("%d:%02d　講完按「完成」", s / 60, s % 60)
            main.postDelayed(this, 500)
        }
    }

    private val dark get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    private val fg get() = if (dark) 0xFFF2F2F5.toInt() else 0xFF1C1C1E.toInt()
    private val bg get() = if (dark) 0xFF1B1B1F.toInt() else 0xFFE4E5EA.toInt()
    private val dp get() = resources.displayMetrics.density

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        recorder = Recorder(this)
        // 詞庫比較大，背景載入；載入前打注音會先顯示注音符號
        worker.execute { dict = ZhuyinDict.get(this); main.post { refresh() } }
    }

    override fun onDestroy() {
        recorder.cancel()
        worker.shutdownNow()
        super.onDestroy()
    }

    /* ---------------- 畫面 ---------------- */

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }

        candRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        candScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(candRow, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        root.addView(candScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (46 * dp).toInt()))

        keyboard = KeyboardView(this).also { it.listener = this }
        voicePanel = buildVoicePanel()
        val frame = FrameLayout(this)
        frame.addView(keyboard, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        frame.addView(voicePanel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(frame)
        applyMode()
        return root
    }

    private fun buildVoicePanel(): LinearLayout {
        val p = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setBackgroundColor(bg); visibility = View.GONE; isClickable = true
        }
        voiceDot = View(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFFFF4F7B.toInt()) }
        }
        p.addView(voiceDot, LinearLayout.LayoutParams((56 * dp).toInt(), (56 * dp).toInt()).apply { bottomMargin = (14 * dp).toInt() })
        voiceStatus = TextView(this).apply { textSize = 20f; setTextColor(fg); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER }
        voiceSub = TextView(this).apply { textSize = 14f; setTextColor(0xFF8E8E98.toInt()); gravity = Gravity.CENTER }
        p.addView(voiceStatus); p.addView(voiceSub)
        val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        voiceCancel = pill("取消", false) { cancelVoice() }
        voiceDone = pill("✓ 完成", true) { finishVoice() }
        btns.addView(voiceCancel); btns.addView(voiceDone)
        p.addView(btns, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (18 * dp).toInt() })
        return p
    }

    private fun pill(text: String, primary: Boolean, onClick: () -> Unit) = TextView(this).apply {
        this.text = text; textSize = 16f; gravity = Gravity.CENTER
        setTextColor(if (primary) 0xFFFFFFFF.toInt() else fg)
        setPadding((26 * dp).toInt(), (12 * dp).toInt(), (26 * dp).toInt(), (12 * dp).toInt())
        background = GradientDrawable().apply {
            cornerRadius = 24 * dp
            setColor(if (primary) 0xFF5B45FF.toInt() else if (dark) 0xFF3A3A40.toInt() else 0xFFFFFFFF.toInt())
        }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = (8 * dp).toInt(); marginEnd = (8 * dp).toInt() }
        setOnClickListener { onClick() }
    }

    private fun chip(text: String, accent: Boolean = false, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text; textSize = if (accent) 14f else 19f; gravity = Gravity.CENTER
        setTextColor(if (accent) 0xFF5B45FF.toInt() else fg)
        if (accent) typeface = Typeface.DEFAULT_BOLD
        setPadding((13 * dp).toInt(), 0, (13 * dp).toInt(), 0)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
        setOnClickListener { onClick() }
    }

    private val styleNames = linkedMapOf(
        "natural" to "自然整理", "verbatim" to "只修字", "bullets" to "條列重點", "formal" to "正式書面", "message" to "訊息口吻",
    )

    /** 沒有候選字時，上方列顯示工具：設定、整理方式、語音輸入。 */
    private fun showToolbar() {
        candRow.removeAllViews()
        candRow.addView(chip("⚙") { openSettings() })
        candRow.addView(chip("✨ " + (styleNames[prefs.style] ?: "自然整理"), accent = true) {
            val keys = styleNames.keys.toList()
            prefs.style = keys[(keys.indexOf(prefs.style) + 1) % keys.size]
            showToolbar()
        })
        candRow.addView(chip("🎤 說寫", accent = true) { startVoice() })
    }

    private fun showCandidates(items: List<Pair<String, () -> Unit>>) {
        candRow.removeAllViews()
        items.forEachIndexed { i, (text, action) ->
            val c = chip(text) { action() }
            if (i == 0) c.typeface = Typeface.DEFAULT_BOLD
            candRow.addView(c)
        }
        candScroll.scrollTo(0, 0)
    }

    /* ---------------- 輸入框狀態 ---------------- */

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        resetComposing()
        capsLock = false
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        mode = when {
            cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE || cls == InputType.TYPE_CLASS_DATETIME -> Mode.SYMBOLS
            cls == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_URI || isPassword(info)) -> Mode.ENGLISH
            else -> lang
        }
        keyboard.enterLabel = when (info.imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_GO -> "前往"
            EditorInfo.IME_ACTION_SEARCH -> "搜尋"
            EditorInfo.IME_ACTION_SEND -> "傳送"
            EditorInfo.IME_ACTION_NEXT -> "下一步"
            EditorInfo.IME_ACTION_DONE -> "完成"
            else -> "⏎"
        }
        applyMode()
        hideVoicePanel()
    }

    override fun onFinishInput() {
        super.onFinishInput()
        if (recorder.isRecording) cancelVoice()
        resetComposing()
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        // 使用者自己點了別的地方，就放棄目前組字
        if (isComposing() && (candidatesStart == -1 || newSelStart != candidatesEnd || newSelEnd != candidatesEnd)) {
            syls.clear(); cur.clear()
            currentInputConnection?.finishComposingText()
            refresh()
        }
    }

    private fun isPassword(info: EditorInfo?): Boolean {
        info ?: return false
        val v = info.inputType and InputType.TYPE_MASK_VARIATION
        return v == InputType.TYPE_TEXT_VARIATION_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || v == (InputType.TYPE_NUMBER_VARIATION_PASSWORD)
    }

    private fun applyMode() {
        if (!::keyboard.isInitialized) return
        keyboard.rows = when (mode) { Mode.ZHUYIN -> Layouts.zhuyin; Mode.ENGLISH -> Layouts.english; Mode.SYMBOLS -> Layouts.symbols }
        keyboard.shifted = mode == Mode.ENGLISH && capsLock
        keyboard.spaceLabel = if (mode == Mode.ZHUYIN) "注音" else "空白"
        refresh()
    }

    /* ---------------- 按鍵 ---------------- */

    override fun onKey(key: Key) {
        val ic = currentInputConnection ?: return
        when (key.action) {
            Action.CHAR -> typeChar(key.value)
            Action.SPACE -> {
                if (mode == Mode.ZHUYIN && !cur.isEmpty) { syls.add(cur.finish(ZhuyinSyllable.TONE1)); afterSyllable() }
                else if (mode == Mode.ZHUYIN && syls.isNotEmpty()) commitAll()
                else ic.commitText(" ", 1)
            }
            Action.BACKSPACE -> when {
                cur.backspace() -> refresh()
                syls.isNotEmpty() -> { syls.removeAt(syls.size - 1); refresh() }
                else -> { clearAssoc(); ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL)); ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL)) }
            }
            Action.ENTER -> {
                if (isComposing()) { commitAll(); return }
                val info = currentInputEditorInfo
                val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
                val multiLine = ((info?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
                val noEnterAction = ((info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
                if (!multiLine && !noEnterAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) ic.performEditorAction(action)
                else { ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)); ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER)) }
            }
            Action.SHIFT -> {
                val now = System.currentTimeMillis()
                if (now - lastShiftTap < 350) { capsLock = true; keyboard.shifted = true }
                else { capsLock = false; keyboard.shifted = !keyboard.shifted }
                lastShiftTap = now
            }
            Action.SYMBOLS -> { commitAll(); mode = if (mode == Mode.SYMBOLS) lang else Mode.SYMBOLS; applyMode() }
            Action.LANG -> { commitAll(); lang = if (lang == Mode.ZHUYIN || mode == Mode.ZHUYIN) Mode.ENGLISH else Mode.ZHUYIN; mode = lang; applyMode() }
            Action.VOICE -> startVoice()
        }
    }

    private fun typeChar(s: String) {
        val ic = currentInputConnection ?: return
        val c = s.firstOrNull() ?: return
        if (mode == Mode.ZHUYIN && s.length == 1 && ZhuyinSyllable.isZhuyin(c)) {
            clearAssoc()
            if (ZhuyinSyllable.kindOf(c) == ZhuyinSyllable.Kind.TONE) {
                if (!cur.isEmpty) { syls.add(cur.finish(c)); afterSyllable() }
            } else {
                cur.type(c); refresh()
            }
            return
        }
        // 標點、英文、數字：先把組字送出
        commitAll(showAssoc = false)
        if (mode == Mode.ENGLISH && keyboard.shifted) {
            ic.commitText(s.uppercase(), 1)
            if (!capsLock) keyboard.shifted = false
        } else ic.commitText(s, 1)
    }

    private fun afterSyllable() {
        // 太長就先把前面送出，避免組字區無限變長
        if (syls.size >= 24) {
            val d = dict
            if (d != null) {
                val first = d.convert(syls).first()
                currentInputConnection?.commitText(first.text, 1)
                repeat(first.end) { syls.removeAt(0) }
            }
        }
        refresh()
    }

    /* ---------------- 組字與候選 ---------------- */

    private fun isComposing() = syls.isNotEmpty() || !cur.isEmpty

    private fun composedText(): String {
        val d = dict
        val conv = if (d != null) d.convert(syls).joinToString("") { it.text } else syls.joinToString("")
        return conv + cur.display()
    }

    private fun refresh() {
        if (!::candRow.isInitialized) return
        val ic = currentInputConnection
        if (isComposing()) ic?.setComposingText(composedText(), 1)
        val d = dict
        if (syls.isNotEmpty() && d != null) {
            showCandidates(d.candidates(syls).map { (text, n) -> text to { pickCandidate(text, n) } })
        } else if (!isComposing()) {
            showToolbar()
        } else {
            candRow.removeAllViews()
        }
    }

    private fun pickCandidate(text: String, n: Int) {
        val ic = currentInputConnection ?: return
        val d = dict
        d?.learn(syls.subList(0, n), text)
        val rest = ArrayList(syls.subList(n, syls.size))
        ic.commitText(text, 1)
        syls.clear(); syls.addAll(rest)
        if (isComposing()) refresh() else showAssoc(text)
    }

    private fun commitAll(showAssoc: Boolean = true) {
        if (!isComposing()) return
        val ic = currentInputConnection
        // 沒打完的注音（沒有聲調）就丟掉
        cur.clear()
        val text = composedText()
        if (text.isNotEmpty()) ic?.commitText(text, 1) else ic?.commitText("", 1)
        syls.clear()
        if (showAssoc && text.isNotEmpty()) showAssoc(text) else refresh()
    }

    private var assocShowing = false

    /** 聯想詞：打完一個詞後，猜下一個字。 */
    private fun showAssoc(after: String) {
        val d = dict
        val words = if (mode == Mode.ZHUYIN && d != null) d.associated(after.last()) else emptyList()
        if (words.isEmpty()) { assocShowing = false; refresh(); return }
        assocShowing = true
        showCandidates(words.map { w -> w to { currentInputConnection?.commitText(w, 1); showAssoc(w) } })
    }

    private fun clearAssoc() { if (assocShowing) { assocShowing = false; refresh() } }

    private fun resetComposing() {
        syls.clear(); cur.clear(); assocShowing = false
        currentInputConnection?.finishComposingText()
        refresh()
    }

    /* ---------------- 語音輸入（說寫） ---------------- */

    private fun startVoice() {
        if (voiceBusy || recorder.isRecording) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast("請先在設定裡允許使用麥克風"); openSettings(); return
        }
        if (prefs.geminiKey.isEmpty()) { toast("請先在設定裡填入 Gemini API 金鑰"); openSettings(); return }
        if (isPassword(currentInputEditorInfo)) { toast("密碼欄位不能用語音輸入"); return }
        commitAll(showAssoc = false)
        try {
            recorder.start()
        } catch (e: Exception) {
            toast("無法開始錄音：${e.message}"); return
        }
        voicePanel.visibility = View.VISIBLE
        voiceStatus.text = "正在聽…"
        voiceSub.text = "0:00　講完按「完成」"
        voiceDone.visibility = View.VISIBLE; voiceCancel.visibility = View.VISIBLE
        pulse = ObjectAnimator.ofFloat(voiceDot, View.ALPHA, 1f, 0.35f).apply {
            duration = 700; repeatMode = ValueAnimator.REVERSE; repeatCount = ValueAnimator.INFINITE; start()
        }
        main.post(ticker)
    }

    private fun cancelVoice() {
        recorder.cancel()
        hideVoicePanel()
    }

    private fun finishVoice() {
        if (!recorder.isRecording) return
        val ms = recorder.stop()
        if (ms < 700) { voiceSub.text = ""; showVoiceMessage("太短了，再按一次麥克風說說看"); return }

        voiceBusy = true
        pulse?.cancel(); voiceDot.alpha = 1f
        voiceStatus.text = "整理中…"
        voiceSub.text = when (prefs.polishEngine) {
            Prefs.ENGINE_GEMINI -> "Gemini 辨識＋整理"
            Prefs.ENGINE_NONE -> "Gemini 辨識"
            Prefs.HAIKU -> "Gemini 辨識 → Claude Haiku 5.5 整理"
            else -> "Gemini 辨識 → Claude Sonnet 5.5 整理"
        }
        voiceDone.visibility = View.GONE; voiceCancel.visibility = View.GONE

        val ctx = VoicePipeline.Context(appName(), if (prefs.useContext) currentInputConnection?.getTextBeforeCursor(300, 0)?.toString() else null)
        val pipeline = VoicePipeline(prefs)
        val file = recorder.file
        worker.execute {
            val result = runCatching { pipeline.run(file, ctx) }
            file.delete()
            main.post {
                voiceBusy = false
                result.onSuccess { r ->
                    if (r.text.isNotBlank()) currentInputConnection?.commitText(r.text, 1)
                    if (r.warning != null) toast(r.warning)
                    if (r.text.isBlank()) showVoiceMessage("沒有聽到內容") else hideVoicePanel()
                }.onFailure { e ->
                    showVoiceMessage(if (e is VoiceError) e.message ?: "發生錯誤" else "發生錯誤：${e.message}")
                }
            }
        }
    }

    private fun showVoiceMessage(msg: String) {
        pulse?.cancel()
        voiceStatus.text = msg
        voiceSub.text = ""
        voiceDone.visibility = View.GONE
        voiceCancel.visibility = View.GONE
        main.postDelayed({ if (!recorder.isRecording && !voiceBusy) hideVoicePanel() }, 2800)
    }

    private fun hideVoicePanel() {
        if (!::voicePanel.isInitialized) return
        pulse?.cancel(); pulse = null
        main.removeCallbacks(ticker)
        voicePanel.visibility = View.GONE
    }

    private fun appName(): String? {
        val pkg = currentInputEditorInfo?.packageName ?: return null
        return try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) { pkg }
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}
