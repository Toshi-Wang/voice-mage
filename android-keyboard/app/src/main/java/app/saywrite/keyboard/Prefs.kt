package app.saywrite.keyboard

import android.content.Context
import android.content.SharedPreferences

/** 設定值。金鑰只存在這支手機上。 */
class Prefs(ctx: Context) {
    private val sp: SharedPreferences = ctx.getSharedPreferences("saywrite", Context.MODE_PRIVATE)

    var geminiKey: String
        get() = sp.getString("gemini_key", "")!!.trim()
        set(v) = sp.edit().putString("gemini_key", v.trim()).apply()

    var geminiModel: String
        get() = sp.getString("gemini_model", DEFAULT_GEMINI_MODEL)!!.trim().ifEmpty { DEFAULT_GEMINI_MODEL }
        set(v) = sp.edit().putString("gemini_model", v.trim()).apply()

    var claudeKey: String
        get() = sp.getString("claude_key", "")!!.trim()
        set(v) = sp.edit().putString("claude_key", v.trim()).apply()

    /** 整理引擎：gemini / claude-haiku-5-5 / claude-sonnet-5-5 / none */
    var polishEngine: String
        get() = sp.getString("polish_engine", ENGINE_GEMINI)!!
        set(v) = sp.edit().putString("polish_engine", v).apply()

    /** 整理方式：natural / verbatim / bullets / formal / message */
    var style: String
        get() = sp.getString("style", "natural")!!
        set(v) = sp.edit().putString("style", v).apply()

    var outputScript: String
        get() = sp.getString("output_script", "繁體中文（台灣用語）")!!
        set(v) = sp.edit().putString("output_script", v).apply()

    /** 是否把游標前的文字一起送出，幫助判斷上下文 */
    var useContext: Boolean
        get() = sp.getBoolean("use_context", false)
        set(v) = sp.edit().putBoolean("use_context", v).apply()

    /** 使用者詞庫：一行一個詞，或「錯字 => 正確」 */
    var dictionary: String
        get() = sp.getString("dictionary", "")!!
        set(v) = sp.edit().putString("dictionary", v).apply()

    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-3.5-flash-lite"
        const val ENGINE_GEMINI = "gemini"
        const val ENGINE_NONE = "none"
        const val HAIKU = "claude-haiku-5-5"
        const val SONNET = "claude-sonnet-5-5"
    }
}
