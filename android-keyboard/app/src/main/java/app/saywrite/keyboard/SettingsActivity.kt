package app.saywrite.keyboard

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView

/** 設定頁：啟用鍵盤、麥克風權限、金鑰、整理方式、詞庫。 */
class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var col: LinearLayout
    private lateinit var status: TextView

    private val dark get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    private val fg get() = if (dark) 0xFFEEECF7.toInt() else 0xFF1D1B29.toInt()
    private val mute = 0xFF8A879C.toInt()
    private val dp get() = resources.displayMetrics.density
    private fun px(v: Int) = (v * dp).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(20), px(24), px(20), px(40)) }
        val scroll = ScrollView(this).apply { setBackgroundColor(if (dark) 0xFF14121F.toInt() else 0xFFF6F5FB.toInt()); addView(col) }
        setContentView(scroll)
        build()
    }

    override fun onResume() { super.onResume(); updateStatus() }

    private fun build() {
        col.addView(text("說寫鍵盤", 26f, bold = true))
        col.addView(text("注音＋英文鍵盤，按 🎤 講話，自動幫你去贅字、理順、選對字。", 15f, color = mute).apply { setPadding(0, px(4), 0, px(12)) })

        section("1. 開始使用")
        status = text("", 14f, color = mute)
        col.addView(status)
        col.addView(button("啟用「說寫鍵盤」") { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) })
        col.addView(button("切換成「說寫鍵盤」") { (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker() })
        col.addView(button("允許使用麥克風") {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) updateStatus()
            else requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        })

        section("2. 語音辨識：Gemini（免費額度）")
        col.addView(hint("到 Google AI Studio 免費申請金鑰。免費額度的資料可能會被 Google 用來改進產品。"))
        col.addView(button("開啟 aistudio.google.com 申請金鑰") { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))) })
        col.addView(label("Gemini API 金鑰"))
        col.addView(field(prefs.geminiKey, "AIza…", secret = true) { prefs.geminiKey = it })
        col.addView(label("Gemini 模型（需要支援語音、有免費額度）"))
        col.addView(field(prefs.geminiModel, Prefs.DEFAULT_GEMINI_MODEL) { prefs.geminiModel = it })

        section("3. 整理文字")
        col.addView(radios(
            listOf(
                Prefs.ENGINE_GEMINI to "Gemini 一起整理（免費，預設）",
                Prefs.HAIKU to "Claude Haiku 5.5 整理（快、便宜）",
                Prefs.SONNET to "Claude Sonnet 5.5 整理（品質較好）",
                Prefs.ENGINE_NONE to "不整理，只轉成文字",
            ), prefs.polishEngine,
        ) { prefs.polishEngine = it })
        col.addView(label("Claude API 金鑰（選 Claude 整理時才需要，到 platform.claude.com 申請）"))
        col.addView(field(prefs.claudeKey, "sk-ant-…", secret = true) { prefs.claudeKey = it })

        col.addView(label("整理方式（鍵盤上方的 ✨ 也可以切換）"))
        col.addView(radios(
            listOf("natural" to "自然整理", "verbatim" to "只修字", "bullets" to "條列重點", "formal" to "正式書面", "message" to "訊息口吻"),
            prefs.style,
        ) { prefs.style = it })

        col.addView(label("輸出文字"))
        col.addView(radios(
            listOf("繁體中文（台灣用語）" to "繁體中文（台灣用語）", "簡體中文" to "簡體中文", "跟原話相同的語言" to "跟原話相同"),
            prefs.outputScript,
        ) { prefs.outputScript = it })

        col.addView(CheckBox(this).apply {
            text = "把游標前的文字（最多 300 字）一起送出，幫助判斷上下文"
            setTextColor(fg); isChecked = prefs.useContext
            setOnCheckedChangeListener { _, c -> prefs.useContext = c }
        })

        section("4. 我的詞庫")
        col.addView(hint("一行一個人名、公司名、術語，幫助選對字。也可以寫「錯字 => 正確」。"))
        col.addView(field(prefs.dictionary, "王小明\n克勞德 => Claude", multiLine = true) { prefs.dictionary = it })

        section("試打看看")
        col.addView(field("", "在這裡試用鍵盤", multiLine = true) {})

        col.addView(hint("注音詞庫資料來自 jszhuyin 與小麥注音（McBopomofo），MIT 授權。").apply { setPadding(0, px(24), 0, 0) })
    }

    private fun updateStatus() {
        if (!::status.isInitialized) return
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val current = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith(packageName) == true
        status.text = listOf(
            (if (enabled) "✅" else "⬜") + " 已啟用鍵盤",
            (if (current) "✅" else "⬜") + " 目前使用中",
            (if (mic) "✅" else "⬜") + " 麥克風權限",
            (if (prefs.geminiKey.isNotEmpty()) "✅" else "⬜") + " Gemini 金鑰",
        ).joinToString("　")
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        updateStatus()
    }

    /* ---- 小元件 ---- */

    private fun text(s: String, size: Float, bold: Boolean = false, color: Int = fg) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun section(s: String) = col.addView(text(s, 18f, bold = true).apply { setPadding(0, px(22), 0, px(6)) })
    private fun label(s: String) = text(s, 13f, color = mute).apply { setPadding(0, px(12), 0, px(4)) }
    private fun hint(s: String) = text(s, 13f, color = mute).apply { setPadding(0, 0, 0, px(6)) }

    private fun button(s: String, onClick: () -> Unit) = Button(this).apply {
        text = s; isAllCaps = false; setTextColor(0xFFFFFFFF.toInt())
        background = GradientDrawable().apply { cornerRadius = 12 * dp; setColor(0xFF5B45FF.toInt()) }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(48)).apply { topMargin = px(8) }
        setOnClickListener { onClick() }
    }

    private fun field(value: String, hintText: String, secret: Boolean = false, multiLine: Boolean = false, onChange: (String) -> Unit) =
        EditText(this).apply {
            setText(value); hint = hintText; setTextColor(fg); setHintTextColor(mute)
            inputType = when {
                secret -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                multiLine -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                else -> InputType.TYPE_CLASS_TEXT
            }
            if (multiLine) { minLines = 3; gravity = Gravity.TOP or Gravity.START }
            background = GradientDrawable().apply {
                cornerRadius = 10 * dp; setColor(if (dark) 0xFF1E1B2E.toInt() else 0xFFFFFFFF.toInt())
                setStroke(px(1), if (dark) 0xFF302C46.toInt() else 0xFFE4E2EE.toInt())
            }
            setPadding(px(12), px(10), px(12), px(10))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { onChange(s?.toString() ?: ""); updateStatus() }
            })
        }

    private fun radios(options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) = RadioGroup(this).apply {
        options.forEachIndexed { i, (value, name) ->
            addView(RadioButton(this@SettingsActivity).apply {
                id = 1000 + i; text = name; setTextColor(fg); isChecked = value == selected
                setOnCheckedChangeListener { _, checked -> if (checked) onPick(value) }
            })
        }
    }
}
