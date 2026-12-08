package app.saywrite.keyboard

/**
 * 正在拼的那一個注音音節（聲母、介音、韻母、聲調各一格）。
 * 跟一般注音輸入法一樣：同一格再按一次會取代，按聲調（或空白＝一聲）就完成這個字。
 */
class ZhuyinSyllable {
    var initial: Char? = null
    var medial: Char? = null
    var final: Char? = null

    val isEmpty get() = initial == null && medial == null && final == null

    fun type(c: Char) {
        when (kindOf(c)) {
            Kind.INITIAL -> initial = c
            Kind.MEDIAL -> medial = c
            Kind.FINAL -> final = c
            else -> {}
        }
    }

    /** 刪掉最後輸入的那一格；回傳是否有東西被刪掉。 */
    fun backspace(): Boolean = when {
        final != null -> { final = null; true }
        medial != null -> { medial = null; true }
        initial != null -> { initial = null; true }
        else -> false
    }

    fun clear() { initial = null; medial = null; final = null }

    fun display(): String = listOfNotNull(initial, medial, final).joinToString("")

    /** 加上聲調，回傳詞庫用的音節字串（一聲不標）。 */
    fun finish(tone: Char): String {
        val t = if (tone == TONE1) "" else tone.toString()
        val s = display() + t
        clear()
        return s
    }

    enum class Kind { INITIAL, MEDIAL, FINAL, TONE, OTHER }

    companion object {
        const val TONE1 = 'ˉ'
        val TONES = setOf(TONE1, 'ˊ', 'ˇ', 'ˋ', '˙')

        fun kindOf(c: Char): Kind = when (c) {
            in 'ㄅ'..'ㄙ' -> Kind.INITIAL   // ㄅ–ㄙ
            'ㄧ', 'ㄨ', 'ㄩ' -> Kind.MEDIAL
            in 'ㄚ'..'ㄦ' -> Kind.FINAL    // ㄚ–ㄦ
            in TONES -> Kind.TONE
            else -> Kind.OTHER
        }

        fun isZhuyin(c: Char) = kindOf(c) != Kind.OTHER
    }
}
